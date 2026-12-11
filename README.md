# Dental Flow — backend

API Spring Boot com Java 21. O projeto Maven fica em `api/`; código em `api/src/main/` e testes em `api/src/test/`.

## Desenvolvimento e verificação

```bash
cd api
sh ./mvnw -B -ntp verify
sh ./mvnw spring-boot:run
```

`verify` executa testes, empacota o JAR e aplica os limites existentes do JaCoCo: 90% de linhas e 80% de branches. `MySqlIntegrationTest` sobe a API inteira contra um MySQL 8.4 real (Testcontainers): o Flyway cria o esquema do zero, carrega os dados fictícios de `src/test/resources/db/testdata` e os testes exercitam login, renovação, bloqueio, perfis, isolamento entre clínicas e o painel pela view real. Sem Docker na máquina essa classe é pulada; no CI ela roda. Para iniciar a API, configure um MySQL acessível pelas variáveis `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`. O contexto HTTP é `/dentalflow-api/v1`, na porta 8080. Não use credenciais reais nos arquivos versionados.

## Contratos da clínica

| Rota | Comportamento |
| --- | --- |
| `GET /dashboard/overview?year=&month=&dentistId=` | Painel da clínica autenticada para quem tem `DASHBOARD_READ`. Resultado real deduz as saídas de materiais do saldo dos mapas. A série tem 12 meses e o filtro por dentista omite o resultado real por não haver rateio do material. Os detalhes das pendências exigem acesso às áreas correspondentes. |
| `GET /dashboard/recall?offset=&limit=` | Pacientes ativos com último atendimento há mais de seis meses e sem agendamento em aberto a partir da data atual. A primeira página também aparece no Painel. |
| `GET /dashboard?year=&month=` | Contrato mensal anterior, baseado na view, continua disponível para consumidores existentes. |
| `GET /insurance-claims`, `GET /insurance-claims/{id}` e `GET /insurance-claims/summary` | Lista, histórico e indicadores de cobranças da clínica para quem tem `CLAIM_READ`. Lista e indicadores usam `year`, `month` e o `dentistId` opcional para filtrar pela data do atendimento. |
| `GET /insurance-claims/eligible` e `POST /insurance-claims` | Consulta e registra cobranças para atendimentos com forma de pagamento Convênio em mapas fechados. A criação exige `CLAIM_CREATE` e admite uma cobrança por atendimento. |
| `PUT /insurance-claims/{id}` e `POST /insurance-claims/{id}/events` | Atualização com `CLAIM_UPDATE` e controle por `version`. O histórico registra envio, retorno, glosa, recurso, recuperação e encerramento. Conflitos retornam HTTP 409 com código `CNV001`. |
| `GET /appointment?from=&to=` | Período inclusivo com até 31 dias. O parâmetro `dentistId` é opcional. `date` continua disponível para um único dia. |
| `POST /appointment` e `PUT /appointment/{id}` | A API valida a reserva em transação. Horário passado, fora da jornada ou bloqueado retorna HTTP 409 com código `AGD002`. A comparação usa o relógio da API (`America/Sao_Paulo` no Compose). Sobreposição retorna HTTP 409 com código `AGD001`. É possível atualizar situação e observações de consultas passadas quando a reserva é mantida. A edição preserva a situação quando o corpo omite `status`. Alterar `status` exige a permissão da ação. |
| `PATCH /patient/{id}/status?active=` e `GET /patient/{id}/history` | Altera a situação sem apagar a ficha. O histórico inclui pagamentos dos mapas do dia para quem recebe `PATIENT_PAYMENTS`. |
| `GET /clinic/{id}` e `PUT /clinic/{id}` | Consulta e edição da própria clínica com permissões separadas. A consulta aos catálogos usados pela Agenda segue disponível para quem tem acesso à Agenda. |
| `GET /user`, `POST /user`, `PUT /user/{id}` e `PATCH /user/{id}/status?active=` | Gestão de acessos da clínica pelo Dentista. A desativação preserva o cadastro e revoga as sessões. A troca de perfil também revoga as sessões. |
| `GET /user/{id}/permissions` e `PUT /user/{id}/permissions` | Consulta os padrões do perfil, as permissões efetivas e as opções aplicáveis a outra conta da mesma clínica. O `PUT` recebe `{"permissions":[...]}` com a seleção completa e revoga as sessões quando há mudança. |
| `PUT /auth/password` | Troca a senha e emite uma sessão para o navegador atual. Tokens anteriores perdem acesso. |
| `GET /auth/preferences` e `PUT /auth/preferences` | Lê e grava as preferências do usuário identificado pelo token. O JSON usa `textScale` de 100 a 200, `theme` com `LIGHT`, `DARK` ou `CONTRAST` e `vlibrasEnabled` booleano. Contas sem preferências gravadas recebem 100, `LIGHT` e `false`. |

O login bloqueia por 15 minutos após cinco falhas associadas ao mesmo login ou ao mesmo IP. O nginx repassa o endereço do cliente à API. Os limites podem ser definidos por `DENTALFLOW_SECURITY_MAX_LOGIN_FAILURES` e `DENTALFLOW_SECURITY_MAX_IP_FAILURES`.

O login, a renovação e `/auth/me` enviam `permissions` com as operações autorizadas. A migração Flyway V6 guarda as concessões e retiradas de cada conta na tabela `permissao_usuario`. Contas sem personalizações partem do padrão do perfil. Mapa do dia exige vínculo com dentista. A gestão de outros acessos exige perfil Dentista.

O Flyway V7 cria `cobranca_convenio` e `cobranca_convenio_evento`. Valores da cobrança, glosa e recuperação são armazenados com duas casas decimais. O resumo soma a parte glosada ainda pendente e o saldo encerrado em indicadores distintos. Cobranças sem valor informado aparecem na contagem e ficam fora da soma.

## Jornada, clínicas e administração (Fase 7)

| API | Regra |
| --- | --- |
| `GET /dentist/{id}/schedule` | Retorna a jornada e os bloqueios. `from` e `to` delimitam até 31 dias. Sem datas, lista bloqueios em vigor ou futuros. |
| `PUT /dentist/{id}/work-hours` | Substitui a jornada com uma lista de `{weekday, start, end}`. A semana usa segunda = 1 e domingo = 7. Uma lista vazia deixa a jornada sem restrição. |
| `POST /dentist/{id}/blocks` e `DELETE /dentist/{id}/blocks/{blockId}` | Cria ou remove um bloqueio. Campos de criação `start`, `end`, `type` (`FOLGA`, `FERIAS`, `AUSENCIA`) e `reason`. |
| `GET /dentist/{id}/performance?year=&month=` | Seis meses de desempenho até o mês selecionado. Faturamento vem das linhas de atendimento dos mapas. Pacientes novos seguem a regra do primeiro atendimento na clínica. |
| `POST /clinic` e `GET /clinic/{id}/members?search=&offset=` | A proprietária cria clínicas e consulta os acessos de uma clínica sob sua gestão. |
| `PUT /clinic/{id}/members/{userId}` e `DELETE /clinic/{id}/members/{userId}` | Concede ou remove acesso adicional. `dentistId` é opcional e pertence à unidade de destino. A clínica de origem é gerenciada na conta. |
| `GET /dashboard/clinics` e `GET /insurance-claims/clinics` | Dados por clínica administrada pela proprietária, para `year` e `month`. |
| `GET /system/overview`, `/system/backups`, `/system/audit`, `/system/people` e `/system/sessions` | Consultas exclusivas do perfil técnico `ADMIN`. |
| `GET /system/backups/{name}/download`, `POST /system/backups/{name}/restore` e `DELETE /system/sessions/{userId}` | Baixa a cópia, solicita uma restauração com `{"confirmation":"RESTAURAR"}` ou encerra as sessões de uma conta. |
| `PUT /system/backups/schedule` e `POST /system/backups/rehearsal` | Grava a agenda das cópias (horário da diária, dia e horário do ensaio, quantas diárias e semanais guardar) e pede um ensaio de restauração, que responde `202`. |
| `GET /support/tickets`, `POST /support/tickets`, `GET /support/tickets/{id}` e `POST /support/tickets/{id}/messages` | Pedidos de ajuda da própria pessoa: lista com respostas não lidas, abertura com o contexto da tela, leitura (marca a resposta como lida) e réplica. Exigem conta de clínica. |
| `GET /system/support?status=`, `GET /system/support/{id}`, `POST /system/support/{id}/messages` e `POST /system/support/{id}/resolve` | Fila da equipe técnica por situação, leitura, resposta e encerramento. Exclusivas do perfil `ADMIN`. |

A jornada e os bloqueios usam o Flyway V9. Uma consulta precisa caber inteira num período de trabalho sem bloqueio. A API responde `409 AGD002` quando o horário é indisponível e indica os horários que precisam de remarcação ao tentar restringir uma jornada com consultas existentes. A recepção consulta a área da agenda e dos horários. O dentista tem acesso à sua área, e a proprietária acessa os dentistas da unidade. As permissões individuais continuam valendo para leitura, edição e desempenho.

O Flyway V10 cria os vínculos; a clínica de origem continua na conta. A migração usa o dentista ativo mais antigo de cada clínica como proprietário inicial. A autenticação lista em `clinics` os vínculos com permissões e dentista daquela unidade. Envie `X-Clinic-Id` nas operações da clínica selecionada quando ela for diferente da original. A API confirma o vínculo em cada requisição e confere a clínica dos registros. O contexto padrão continua sendo a clínica de origem. Um CRO pode existir em unidades distintas.

O Flyway V11 separa o perfil técnico sem clínica e cria a tabela das métricas. Para provisionar a conta, defina `DENTALFLOW_ADMIN_LOGIN` e `DENTALFLOW_ADMIN_PASSWORD` na primeira inicialização. A API gera o hash da senha e preserva a senha da conta em inicializações seguintes. As métricas cobrem requisições tratadas pela aplicação, com média, P95 e erros por rota parametrizada por até sete dias. A auditoria expõe metadados da ação e do autor.

O serviço `backup` do Compose usa `DENTALFLOW_BACKUP_DIRECTORY` para disponibilizar cópias ao backend e `DENTALFLOW_BACKUP_CONTROL` para coordenar a restauração. A lista usa cópias concluídas e o download exige sessão técnica. O Painel recebe somente o estado da cópia anterior em `/dashboard/backup-status`. A API pública `/actuator/health` indica indisponibilidade do banco caso o sistema não consiga autenticar a equipe técnica.

`GET /system/backups` também devolve a agenda das cópias, a situação do ensaio (`IDLE`, `PENDING` ou `RUNNING`), os últimos 40 eventos do serviço (cópias, ensaios e restaurações, com resultado, duração e motivo da falha) e o espaço livre. A API troca arquivos com o serviço pela pasta de controle: grava `schedule` e `rehearsal.request` e lê `events.log`. A agenda vale entre 3 e 30 cópias diárias e até 12 semanais. O ensaio é recusado se já houver um pedido ou se não existir cópia diária ou semanal.

O Flyway V12 cria `suporte_pedido` e `suporte_mensagem`. O pedido nasce `ABERTO`; a resposta da equipe passa a `AGUARDANDO_CLINICA` e marca como não lida para a clínica; a réplica da clínica volta a `EM_ANDAMENTO`; o encerramento passa a `RESOLVIDO`. O texto aceita até 2.000 caracteres e é recusado se tiver um CPF. O contexto anexado (tela, versão, navegador e último erro) perde parâmetros de endereço e CPFs e tem tamanho limitado. Respostas e encerramentos entram na auditoria.

## Imagem Docker e GitHub Actions

O `Dockerfile` na raiz compila o projeto com Java 21 e executa o JAR com JRE, usuário sem privilégios e verificação HTTP do endpoint público `/dentalflow-api/v1/actuator/health` (o Swagger só liga no perfil `dev`). Essa verificação indica disponibilidade HTTP; não substitui testes das operações de banco. Build local opcional:

```bash
docker build -t dentalflow-backend:local .
```

O workflow `.github/workflows/docker.yml` valida testes, cobertura e Dockerfile em pull requests, pushes na `main` e execução manual. Somente execuções da `main` aprovadas publicam no Docker Hub:

- `jorglcs/dentalflow-backend:sha-<commit completo>` identifica o código publicado.
- `jorglcs/dentalflow-backend:latest` acompanha o topo validado da `main`.
- Ambas incluem `linux/amd64` e `linux/arm64`.

Publicações são serializadas. Depois do build, o workflow consulta a `main` e só promove `latest` se o commit continuar atual; execuções antigas mantêm apenas sua tag por commit. Cadastre os secrets `DOCKERHUB_USERNAME` e `DOCKERHUB_TOKEN` nas configurações do GitHub. O repositório `jorglcs/dentalflow-backend` deve ser público. Tokens ficam exclusivamente nos secrets.

## Executar o sistema completo

Para usar as imagens publicadas, clone [infra](https://github.com/DentalFlow-SPTECH/infra) e rode `docker compose up`. A infra fornece MySQL, inicialização da demonstração, variáveis da API e frontend em `http://localhost:5180`. Ao iniciar uma versão nova, o Flyway aplica as migrações pendentes no volume existente. As migrações V5 e V6 criam as tabelas de preferências e permissões individuais.

A documentação de operação e as evidências da entrega ficam no repositório irmão `documentos/`. A existência do workflow não comprova publicação: confirme a execução no GitHub Actions e as tags no Docker Hub.
