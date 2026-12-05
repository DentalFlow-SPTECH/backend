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
 * Sobe a API inteira contra um MySQL 8.4 de verdade: o Flyway cria o esquema do zero (V1, V2), carrega os dados
 * fictícios da demo (V100, só nos testes) e o Hibernate valida o mapeamento. Os testes falam HTTP como o frontend.
 * Sem Docker na máquina, a classe é pulada; no GitHub Actions ela roda.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ApiApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/testdata",
        "dentalflow.security.jwt-secret=segredo-dos-testes-de-integracao-32-bytes",
})
class MySqlIntegrationTest {
    @Container
    @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4").withDatabaseName("dentalFlow");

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
        assertEquals(List.of("1", "2", "100"), versions);
        assertEquals(3, jdbc.queryForObject("select count(*) from dentista where id_clinica = 1", Integer.class));
        assertEquals("year", jdbc.queryForObject("select data_type from information_schema.columns where table_schema = database() "
                + "and table_name = 'vw_dashboard_mensal' and column_name = 'ano'", String.class));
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
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", secondCookie, "X-Requested-With", "XMLHttpRequest").status());
    }

    @Test
    void wrongPasswordsLockTheLoginWithRetryAfter() throws Exception {
        for (int i = 0; i < 5; i++) {
            Reply wrong = login("fantasma", "errada99");
            assertEquals(401, wrong.status());
            assertEquals("Usuário ou senha inválidos.", wrong.json("$.message"));
        }
        Reply locked = login("fantasma", "errada99");
        assertEquals(429, locked.status());
        assertEquals("AUTH004", locked.json("$.code"));
        assertTrue(Integer.parseInt(locked.headers().get("retry-after").getFirst()) > 0);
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

        assertEquals(403, call("GET", "/dashboard?year=2026&month=10", carla, null).status());
        assertEquals(403, call("GET", "/user", carla, null).status());
        assertEquals(403, call("GET", "/inventory/products?clinicId=1", carla, null).status());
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
        assertEquals(401, call("POST", "/auth/refresh", null, null, "Cookie", oldCookie, "X-Requested-With", "XMLHttpRequest").status());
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
