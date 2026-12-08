package dental.flow.api.integration;

import com.jayway.jsonpath.JsonPath;
import dental.flow.api.boot.ApiApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sobe a API inteira contra um MySQL 8.4 de verdade: o Flyway cria o esquema do zero e carrega os dados
 * fictícios da demo (V100, só nos testes) e o Hibernate valida o mapeamento. Os testes falam HTTP como o frontend.
 * Sem Docker na máquina, a classe é pulada; no GitHub Actions ela roda.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ApiApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/testdata",
        "dentalflow.security.jwt-secret=segredo-dos-testes-de-integracao-32-bytes",
        "server.forward-headers-strategy=framework",
})
class MySqlIntegrationTest {
    @Container
    @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("dentalFlow").withStartupTimeoutSeconds(180);

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    record Reply(int status, String body, Map<String, List<String>> headers) {
        <T> T json(String path) {
            return JsonPath.read(body, path);
        }

        Optional<String> refreshCookie() {
            return headers.getOrDefault("set-cookie", List.of()).stream()
                    .filter(value -> value.startsWith("df_refresh=")).findFirst();
        }
    }

    private Reply call(String method, String path, String token, String body, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/dentalflow-api/v1" + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .header("Accept", "application/json");
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body(), response.headers().map());
    }

    private Reply login(String login, String password) throws Exception {
        return call("POST", "/auth/login", null, "{\"login\":\"" + login + "\",\"password\":\"" + password + "\"}");
    }

    private String token(String login) throws Exception {
        Reply reply = login(login, "senha123");
        assertEquals(200, reply.status(), reply.body());
        return reply.json("$.data.accessToken");
    }

    private static String cookieValue(String setCookie) {
        return setCookie.substring(0, setCookie.indexOf(';'));
    }

    @Test
    void schemaComesFromFlywayAndMatchesEntities() {
        List<String> versions = jdbc.queryForList("select version from flyway_schema_history where success = 1 order by installed_rank", String.class);
        assertEquals(List.of("1", "2", "3", "4", "5", "6", "100"), versions);
        assertEquals(3, jdbc.queryForObject("select count(*) from dentista where id_clinica = 1", Integer.class));
        assertEquals("year", jdbc.queryForObject("select data_type from information_schema.columns where table_schema = database() "
                + "and table_name = 'vw_dashboard_mensal' and column_name = 'ano'", String.class));
    }

    @Test
    void preferencesPersistForTheAuthenticatedAccountOnly() throws Exception {
        String path = "/auth/preferences";
        assertEquals(401, call("GET", path, null, null).status());
        String dentist = token("ana");
        String receptionist = token("carla");
        Map<String, Object> defaults = Map.of("textScale", 100, "theme", "LIGHT", "vlibrasEnabled", false);
        Reply initial = call("GET", path, dentist, null);
        assertEquals(200, initial.status(), initial.body());
        assertEquals(defaults, initial.json("$.data"));

        Reply invalid = call("PUT", path, dentist, """
                {"textScale":250,"theme":"DARK","vlibrasEnabled":true}
                """);
        assertEquals(400, invalid.status(), invalid.body());
        Reply updated = call("PUT", path, dentist, """
                {"textScale":125,"theme":"CONTRAST","vlibrasEnabled":true}
                """);
        Map<String, Object> selected = Map.of("textScale", 125, "theme", "CONTRAST", "vlibrasEnabled", true);
        assertEquals(200, updated.status(), updated.body());
        assertEquals(selected, updated.json("$.data"));
        assertEquals(selected, call("GET", path, token("ana"), null).json("$.data"));
        assertEquals(defaults, call("GET", path, receptionist, null).json("$.data"));

        Reply reset = call("PUT", path, dentist, """
                {"textScale":100,"theme":"LIGHT","vlibrasEnabled":false}
                """);
        assertEquals(200, reset.status(), reset.body());
        assertEquals(defaults, call("GET", path, dentist, null).json("$.data"));
    }

    @Test
    void loginRefreshAndLogoutFollowTheSessionRules() throws Exception {
        Reply login = login("ana", "senha123");
        assertEquals(200, login.status(), login.body());
        String cookie = login.refreshCookie().orElseThrow();
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict") && cookie.contains("Path=/dentalflow-api/v1/auth"), cookie);
        String access = login.json("$.data.accessToken");
        String raw = cookieValue(cookie).substring("df_refresh=".length());
        assertEquals(0, jdbc.queryForObject("select count(*) from refresh_token where token_hash = ?", Integer.class, raw),
                "o banco guarda só o hash do token de renovação");

        Reply me = call("GET", "/auth/me", access, null);
        assertEquals(200, me.status());
        assertEquals("DENTISTA", me.json("$.data.accessLevel"));

        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", cookieValue(cookie)).status(),
                "sem X-Requested-With a renovação é recusada");
        Reply renewed = call("POST", "/auth/refresh", null, null, "Cookie", cookieValue(cookie), "X-Requested-With", "XMLHttpRequest");
        assertEquals(200, renewed.status(), renewed.body());
        String rotated = renewed.refreshCookie().orElseThrow();
        assertNotEquals(cookieValue(cookie), cookieValue(rotated));

        Reply reused = call("POST", "/auth/refresh", null, null, "Cookie", cookieValue(cookie), "X-Requested-With", "XMLHttpRequest");
        assertEquals(401, reused.status());
        assertEquals("AUTH005", reused.json("$.code"));
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", cookieValue(rotated), "X-Requested-With", "XMLHttpRequest").status(),
                "reuso derruba também o token mais novo");
        assertTrue(jdbc.queryForObject("select count(*) from auditoria where acao = 'TOKEN_REUSADO'", Integer.class) >= 1);

        Reply second = login("ana", "senha123");
        String secondCookie = cookieValue(second.refreshCookie().orElseThrow());
        assertEquals(204, call("POST", "/auth/logout", null, null, "Cookie", secondCookie, "X-Requested-With", "XMLHttpRequest").status());
        assertEquals(401, call("GET", "/auth/me", second.json("$.data.accessToken"), null).status());
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", secondCookie, "X-Requested-With", "XMLHttpRequest").status());
    }

    @Test
    void wrongPasswordsLockTheLoginWithRetryAfter() throws Exception {
        String ip = "192.0.2.40";
        String malformedLogin = "{\"login\":\"fantasma\",\"password\":\"errada99\"}";
        for (int i = 0; i < 5; i++) {
            Reply wrong = call("POST", "/auth/login", null, malformedLogin, "X-Forwarded-For", ip);
            assertEquals(401, wrong.status());
            assertEquals("Usuário ou senha inválidos.", wrong.json("$.message"));
        }
        Reply locked = call("POST", "/auth/login", null, malformedLogin, "X-Forwarded-For", "192.0.2.41");
        assertEquals(429, locked.status());
        assertEquals("AUTH004", locked.json("$.code"));
        assertTrue(Integer.parseInt(locked.headers().get("retry-after").getFirst()) > 0);
        assertEquals(429, call("POST", "/auth/login", null,
                "{\"login\":\"outro-fantasma\",\"password\":\"errada99\"}", "X-Forwarded-For", ip).status());
        assertEquals(401, call("GET", "/patient?clinicId=1", null, null).status());
        assertEquals(401, call("GET", "/patient?clinicId=1", "token-falso", null).status());
    }

    @Test
    void receptionWorksWithPatientsAndAgendaButNotWithManagement() throws Exception {
        String carla = token("carla");
        Reply created = call("POST", "/patient", carla, """
                {"clinicId":1,"name":"Paciente Integração","cpf":"900.000.000-01","address":"Rua do Teste, 1",
                 "neighborhood":"Centro","zipCode":"01234-567","phone":"11988887777","email":null,"birthDate":"1990-05-20"}""");
        assertTrue(created.status() == 200 || created.status() == 201, created.body());
        Integer patientId = created.json("$.data.id");

        Reply duplicated = call("POST", "/patient", carla, """
                {"clinicId":1,"name":"Outro","cpf":"900.000.000-01","address":"Rua, 2","neighborhood":"Centro",
                 "zipCode":"01234-567","phone":"11988887776","birthDate":"1991-01-01"}""");
        assertEquals(422, duplicated.status(), duplicated.body());

        Reply found = call("GET", "/patient?clinicId=1&name=integra", carla, null);
        assertEquals(200, found.status());
        assertEquals(List.of(patientId), found.json("$.data[*].id"));

        Reply appointment = call("POST", "/appointment", carla, """
                {"clinicId":1,"patientId":%d,"dentistId":1,"procedureId":1,"userId":2,
                 "scheduledAt":"2027-01-11T09:00:00","status":"AGENDADO","notes":"teste"}""".formatted(patientId));
        assertTrue(appointment.status() == 200 || appointment.status() == 201, appointment.body());
        Integer appointmentId = appointment.json("$.data.id");
        Reply confirmed = call("PATCH", "/appointment/" + appointmentId + "/status?status=CONFIRMADO", carla, null);
        assertEquals(200, confirmed.status(), confirmed.body());
        assertEquals("CONFIRMADO", confirmed.json("$.data.status"));
        Reply day = call("GET", "/appointment?date=2027-01-11", carla, null);
        assertTrue(day.<List<Integer>>json("$.data[*].id").contains(appointmentId));

        Reply week = call("GET", "/appointment?from=2027-01-11&to=2027-01-17&dentistId=1", carla, null);
        assertEquals(200, week.status(), week.body());
        assertTrue(week.<List<Integer>>json("$.data[*].id").contains(appointmentId));
        assertEquals(422, call("GET", "/appointment?from=2027-01-01&to=2027-02-01", carla, null).status());
        Reply overlaps = call("POST", "/appointment", carla, """
                {"clinicId":1,"patientId":%d,"dentistId":1,"procedureId":1,
                 "scheduledAt":"2027-01-11T09:05:00","status":"AGENDADO"}""".formatted(patientId));
        assertEquals(409, overlaps.status(), overlaps.body());
        assertEquals("AGD001", overlaps.json("$.code"));

        Reply off = call("PATCH", "/patient/" + patientId + "/status?active=false", carla, null);
        assertEquals(200, off.status(), off.body());
        assertEquals(false, off.<Boolean>json("$.data.active"));
        Reply inactiveBooking = call("POST", "/appointment", carla, """
                {"clinicId":1,"patientId":%d,"dentistId":1,"procedureId":1,
                 "scheduledAt":"2027-01-11T12:00:00","status":"AGENDADO"}""".formatted(patientId));
        assertEquals(422, inactiveBooking.status(), inactiveBooking.body());
        Reply history = call("GET", "/patient/" + patientId + "/history", carla, null);
        assertEquals(200, history.status(), history.body());
        assertEquals(appointmentId, history.<Integer>json("$.data.visits[0].id"));
        assertTrue(history.<List<?>>json("$.data.payments").isEmpty());
        assertEquals(200, call("PATCH", "/patient/" + patientId + "/status?active=true", carla, null).status());

        assertEquals(403, call("GET", "/dashboard?year=2026&month=10", carla, null).status());
        assertEquals(403, call("GET", "/user", carla, null).status());
        assertEquals(403, call("GET", "/inventory/products?clinicId=1", carla, null).status());
    }

    @Test
    void simultaneousBookingsOfTheSameDentistLeaveOneAppointment() throws Exception {
        String carla = token("carla");
        String booking = """
                {"clinicId":1,"patientId":%d,"dentistId":2,"procedureId":1,
                 "scheduledAt":"2027-01-25T11:00:00","status":"AGENDADO"}""";
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> call("POST", "/appointment", carla, booking.formatted(1)));
            var second = pool.submit(() -> call("POST", "/appointment", carla, booking.formatted(2)));
            var replies = List.of(first.get(), second.get());
            assertEquals(List.of(201, 409), replies.stream().map(Reply::status).sorted().toList(), replies.toString());
        }
    }

    @Test
    void accountPermissionsSeparateReadCreateAndMovementAndRevokeOldSessions() throws Exception {
        String ana = token("ana");
        Reply created = call("POST", "/user", ana, """
                {"name":"Recepção Permissões","login":"permissoesteste","password":"senha123",
                 "clinicId":1,"accessLevel":"RECEPCIONISTA","active":true}
                """);
        assertEquals(201, created.status(), created.body());
        Long id = jdbc.queryForObject("select id_usuario from usuario where login = 'permissoesteste'", Long.class);
        String path = "/user/" + id + "/permissions";
        String before = token("permissoesteste");
        assertEquals(403, call("GET", "/inventory/products", before, null).status());
        assertEquals(403, call("GET", path, before, null).status());
        assertEquals(404, call("GET", "/user/90/permissions", ana, null).status());
        assertEquals(422, call("PUT", "/user/1/permissions", ana, "{\"permissions\":[]}").status());
        assertEquals(422, call("PUT", path, ana, "{\"permissions\":[\"INVENTORY_CREATE\"]}").status());
        assertEquals(422, call("PUT", path, ana, "{\"permissions\":[\"MAP_READ\"]}").status());
        assertEquals(422, call("PUT", path, ana, "{}").status());

        String granted = "{\"permissions\":[\"INVENTORY_READ\",\"INVENTORY_CREATE\"]}";
        Reply updated = call("PUT", path, ana, granted);
        assertEquals(200, updated.status(), updated.body());
        assertEquals(401, call("GET", "/inventory/products", before, null).status());
        Reply next = login("permissoesteste", "senha123");
        assertEquals(200, next.status(), next.body());
        assertEquals(List.of("INVENTORY_READ", "INVENTORY_CREATE"), next.json("$.data.user.permissions"));
        String current = next.json("$.data.accessToken");
        assertEquals(200, call("GET", "/inventory/products", current, null).status());
        assertEquals(403, call("GET", "/patient", current, null).status());
        assertEquals(403, call("PATCH", "/user/2/status?active=false", current, null).status());
        assertEquals(403, call("POST", "/inventory/products/1/movements", current, "{}").status());
        assertEquals(403, call("PUT", "/inventory/products/1", current, "{}").status());
        String product = """
                {"name":"Material teste de permissões","unit":"CAIXA","unitCost":10,"minimumStock":0,"initialStock":%d}
                """;
        assertEquals(403, call("POST", "/inventory/products", current, product.formatted(5)).status());
        Reply productCreated = call("POST", "/inventory/products", current, product.formatted(0));
        assertEquals(201, productCreated.status(), productCreated.body());

        assertEquals(200, call("PUT", path, ana, granted).status());
        assertEquals(200, call("GET", "/inventory/products", current, null).status(), "a mesma configuração não encerra a sessão");
        assertEquals(200, call("PUT", path, ana, "{\"permissions\":[]}").status());
        assertEquals(401, call("GET", "/inventory/products", current, null).status());
        assertEquals(403, call("GET", "/inventory/products", token("permissoesteste"), null).status());

        assertEquals(200, call("PUT", path, ana, "{\"permissions\":[\"PATIENT_READ\",\"DASHBOARD_READ\"]}").status());
        String dashboardOnly = token("permissoesteste");
        Reply overview = call("GET", "/dashboard/overview?year=2026&month=10", dashboardOnly, null);
        assertEquals(200, overview.status(), overview.body());
        assertEquals(40750.0, overview.<Number>json("$.data.current.gross").doubleValue());
        assertEquals(List.of(), overview.json("$.data.pending.lowStock.names"));
        assertEquals(List.of(), overview.json("$.data.pending.openMaps.dates"));
        assertEquals(0, overview.<Integer>json("$.data.pending.appointmentsWithoutOutcome.count"));
    }

    @Test
    void reschedulingPermissionDoesNotGrantAStatusChange() throws Exception {
        String ana = token("ana");
        Reply user = call("POST", "/user", ana, """
                {"name":"Recepção Remarcação","login":"remarcacaoteste","password":"senha123",
                 "clinicId":1,"accessLevel":"RECEPCIONISTA","active":true}
                """);
        assertEquals(201, user.status(), user.body());
        Long id = jdbc.queryForObject("select id_usuario from usuario where login = 'remarcacaoteste'", Long.class);
        String permissions = """
                {"permissions":["PATIENT_READ","AGENDA_READ","APPOINTMENT_CREATE","APPOINTMENT_EDIT"]}
                """;
        assertEquals(200, call("PUT", "/user/" + id + "/permissions", ana, permissions).status());
        String receptionist = token("remarcacaoteste");
        String appointment = """
                {"clinicId":1,"patientId":1,"dentistId":1,"procedureId":1,"userId":%d,
                 "scheduledAt":"2027-01-20T%s:00"%s}
                """;
        assertEquals(403, call("POST", "/appointment", receptionist, appointment.formatted(id, "11:00", ",\"status\":\"CANCELADO\"")).status());
        Reply created = call("POST", "/appointment", receptionist, appointment.formatted(id, "11:00", ""));
        assertEquals(201, created.status(), created.body());
        String path = "/appointment/" + created.<Integer>json("$.data.id");
        assertEquals(200, call("PATCH", path + "/status?status=CONFIRMADO", ana, null).status());
        assertEquals(403, call("PATCH", path + "/status?status=FALTOU", receptionist, null).status());
        assertEquals(403, call("PUT", path, receptionist, appointment.formatted(id, "12:00", ",\"status\":\"CANCELADO\"")).status());
        Reply moved = call("PUT", path, receptionist, appointment.formatted(id, "12:00", ""));
        assertEquals(200, moved.status(), moved.body());
        assertEquals("CONFIRMADO", moved.json("$.data.status"));
        assertTrue(moved.<String>json("$.data.scheduledAt").startsWith("2027-01-20T12:00"));
    }

    @Test
    void dentistReadsDashboardFromTheRealViewAndManagesAccess() throws Exception {
        String ana = token("ana");
        Reply dashboard = call("GET", "/dashboard?year=2026&month=10", ana, null);
        assertEquals(200, dashboard.status(), dashboard.body());
        assertTrue(dashboard.<Integer>json("$.data.summary.registeredMapDays") > 0);
        assertTrue(dashboard.<Number>json("$.data.summary.generalGross").doubleValue() > 0);

        Reply map = call("GET", "/daily-map?date=2026-10-27", ana, null);
        assertEquals(200, map.status(), map.body());
        assertEquals(200, call("GET", "/inventory/products?clinicId=1", ana, null).status());

        Reply users = call("GET", "/user", ana, null);
        assertEquals(200, users.status());
        assertFalse(users.body().contains("senha") || users.body().contains("$2a$"), "a listagem não expõe hash de senha");

        Reply before = login("ativacao", "senha123");
        String activeCookie = cookieValue(before.refreshCookie().orElseThrow());
        assertEquals(200, call("PATCH", "/user/92/status?active=false", ana, null).status());
        assertEquals(401, login("ativacao", "senha123").status(), "usuário desativado não entra");
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", activeCookie, "X-Requested-With", "XMLHttpRequest").status(),
                "desativar derruba as sessões abertas");
        assertEquals(200, call("PATCH", "/user/92/status?active=true", ana, null).status());
        assertEquals(200, login("ativacao", "senha123").status());
        assertEquals(422, call("PATCH", "/user/1/status?active=false", ana, null).status(), "não pode desativar a própria conta");
        assertEquals(404, call("PATCH", "/user/90/status?active=false", ana, null).status(), "usuário de outra clínica não aparece");
    }

    @Test
    void ownerOverviewMatchesTheDemoMonth() throws Exception {
        String ana = token("ana");
        Reply overview = call("GET", "/dashboard/overview?year=2026&month=10", ana, null);
        assertEquals(200, overview.status(), overview.body());
        assertEquals(40750.0, overview.<Number>json("$.data.current.gross").doubleValue());
        assertEquals(26445.5, overview.<Number>json("$.data.current.realResult").doubleValue(), 0.001);
        assertEquals(60095.0, overview.<Number>json("$.data.previous.gross").doubleValue());
        assertEquals(10, overview.<Integer>json("$.data.lost.noShows"));
        assertEquals(7, overview.<Integer>json("$.data.lost.cancellations"));
        assertEquals(4630.0, overview.<Number>json("$.data.lost.value").doubleValue());
        assertEquals(49, overview.<Integer>json("$.data.patients.attended"));
        assertEquals(0, overview.<Integer>json("$.data.patients.newPatients"));
        assertEquals(49, overview.<Integer>json("$.data.patients.recurring"));
        assertNull(overview.json("$.data.previousYear.gross"));
        assertEquals("Dra. Júlia Costa", overview.json("$.data.dentists[0].name"));
        assertEquals(51, overview.<Integer>json("$.data.dentists[0].visits"));
        assertEquals("Restauração", overview.json("$.data.procedures[0].name"));
        assertEquals("CARTAO", overview.json("$.data.payments[0].code"));
        assertEquals(14769.0, overview.<Number>json("$.data.payments[0].value").doubleValue());
        assertEquals(605.0, overview.<Number>json("$.data.cardFees").doubleValue());
        assertEquals(12, overview.<List<?>>json("$.data.trend").size());
        assertNull(overview.json("$.data.trend[0].gross"), "novembro de 2025 não tem mapa");
        assertEquals(6, overview.<Integer>json("$.data.pending.openMaps.count"));
        assertEquals(10, overview.<Integer>json("$.data.lastMonthWithData.month"));

        Reply julia = call("GET", "/dashboard/overview?year=2026&month=10&dentistId=3", ana, null);
        assertEquals(18120.0, julia.<Number>json("$.data.current.gross").doubleValue());
        assertNull(julia.json("$.data.current.realResult"));
        assertEquals(1, julia.<List<?>>json("$.data.dentists").size());

        String olga = token("olga");
        Reply foreign = call("GET", "/dashboard/overview?year=2026&month=10", olga, null);
        assertEquals(403, foreign.status(), "recepção não vê o painel");
        assertEquals(403, call("GET", "/dashboard/overview?year=2026&month=10", token("carla"), null).status());
        assertEquals(200, call("GET", "/dashboard/recall?offset=0&limit=20", ana, null).status());
        assertEquals(400, call("GET", "/dashboard/overview?year=2026&month=13", ana, null).status() / 100 * 100);
    }

    @Test
    void otherClinicDataStaysInvisible() throws Exception {
        String olga = token("olga");
        assertEquals(403, call("GET", "/patient?clinicId=1", olga, null).status());
        assertEquals(403, call("GET", "/clinic/1", olga, null).status());
        Reply foreignPatient = call("GET", "/patient/1", olga, null);
        assertTrue(foreignPatient.status() == 403 || foreignPatient.status() == 404, foreignPatient.body());
        assertFalse(foreignPatient.body().contains("cpf"));
    }

    @Test
    void passwordChangeKeepsOnlyTheNewSession() throws Exception {
        Reply first = login("teste", "senha123");
        String access = first.json("$.data.accessToken");
        String oldCookie = cookieValue(first.refreshCookie().orElseThrow());

        Reply weak = call("PUT", "/auth/password", access, "{\"currentPassword\":\"senha123\",\"newPassword\":\"curta\"}");
        assertTrue(weak.status() >= 400 && weak.status() < 500, weak.body());
        Reply wrongCurrent = call("PUT", "/auth/password", access, "{\"currentPassword\":\"errada99\",\"newPassword\":\"novaSenha2027\"}");
        assertTrue(wrongCurrent.status() >= 400 && wrongCurrent.status() < 500, wrongCurrent.body());

        Reply changed = call("PUT", "/auth/password", access, "{\"currentPassword\":\"senha123\",\"newPassword\":\"novaSenha2027\"}");
        assertEquals(200, changed.status(), changed.body());
        assertTrue(changed.refreshCookie().isPresent(), "a sessão atual recebe um cookie novo");
        assertEquals(401, call("GET", "/auth/me", access, null).status());
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", oldCookie, "X-Requested-With", "XMLHttpRequest").status());
        assertEquals(200, call("GET", "/auth/me", changed.json("$.data.accessToken"), null).status());
        assertEquals(401, login("teste", "senha123").status());
        assertEquals(200, login("teste", "novaSenha2027").status());
        assertTrue(jdbc.queryForObject("select count(*) from auditoria where acao = 'SENHA_ALTERADA'", Integer.class) >= 1);
    }

    @Test
    void errorsDoNotLeakInternals() throws Exception {
        Reply broken = call("POST", "/auth/login", null, "{\"login\":");
        assertEquals(400, broken.status());
        assertEquals("REQ001", broken.json("$.code"));
        assertFalse(broken.body().contains("Exception") || broken.body().contains("JSON parse"));
        assertEquals(404, call("GET", "/v3/api-docs", null, null).status(), "Swagger desligado fora do perfil dev");
        assertEquals("{\"status\":\"UP\"}", call("GET", "/actuator/health", null, null).body());
    }
}
