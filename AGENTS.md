# AGENTS.md — `controle-ferias-api`

Guia de referência rápida para agentes e desenvolvedores que trabalham na API de Controle de Férias da SEPLAG-PB.

---

## 1. Visão Geral

API REST em Spring Boot para gestão de servidores, períodos aquisitivos, afastamentos, ocorrências de suspensão/retomada e solicitações de férias (gozo e indenização), aplicando regras estatutárias da **LC 58/2003 (Arts. 79, 80 e 81)**.

- **Pacote base:** `br.gov.pb.seplag.controleferias`
- **Front-end esperado (CORS):** `http://localhost:5173` (React/Vite)

---

## 2. Stack Tecnológica

| Camada | Tecnologia / Versão |
| --- | --- |
| Linguagem | Java 25 (`<java.version>25</java.version>`) |
| Framework | Spring Boot `4.0.6` (`webmvc`, `data-jpa`, `security`, `validation`) |
| Build | Maven via Maven Wrapper (`mvnw` / `mvnw.cmd` — Maven `3.9.15`) |
| Banco de Dados | PostgreSQL (`org.postgresql:postgresql`) |
| Migrações / Schema | Flyway (`flyway-database-postgresql`) + Hibernate (`spring.jpa.hibernate.ddl-auto=update`) |
| Autenticação | Spring Security (Stateless) + JWT Auth0 (`com.auth0:java-jwt:4.4.0`, HMAC256, validade 8h) + `BCryptPasswordEncoder` |
| Produtividade | Lombok (annotation processor configurado no `maven-compiler-plugin`) |
| Testes | JUnit + Spring Boot 4 test starters (`webmvc-test`, `data-jpa-test`, `flyway-test`, `validation-test`) |

---

## 3. Estrutura do Projeto

```text
src/main/
├── java/br/gov/pb/seplag/controleferias/
│   ├── ControleFeriasApiApplication.java   # Ponto de entrada Spring Boot
│   ├── config/
│   │   └── CorsConfig.java                 # CORS liberado para http://localhost:5173
│   ├── controller/                         # Endpoints REST (/api/v1/...)
│   │   ├── AutenticacaoController.java
│   │   ├── ServidorController.java
│   │   ├── PeriodoAquisitivoController.java
│   │   ├── OcorrenciaPeriodoController.java
│   │   └── FeriasController.java
│   ├── domain/                             # Entidades JPA e Enums
│   │   ├── Servidor.java
│   │   ├── PeriodoAquisitivo.java
│   │   ├── SolicitacaoFerias.java
│   │   ├── Afastamento.java
│   │   ├── OcorrenciaPeriodoAquisitivo.java
│   │   ├── Usuario.java
│   │   └── ModalidadeFerias / TipoAfastamento / TipoOcorrenciaPeriodo / UserRole
│   ├── dto/                                # Records e DTOs de request/response
│   ├── repository/                         # Repositórios Spring Data JPA
│   ├── security/                           # Filtro JWT, TokenService, SecurityConfigurations
│   └── service/                            # Regras de negócio
│       ├── FeriasService.java              # Fracionamento, FIFO, Arts. 79/80/81, alertas de risco
│       ├── ServidorService.java            # Cadastro, desligamento, afastamentos, períodos acumulados
│       ├── PeriodoAquisitivoService.java   # Geração, suspensão e retomada de ciclos
│       └── CalculadoraPeriodoService.java  # Cálculo dinâmico e sincronização de períodos disponíveis
└── resources/
    ├── application.properties              # Datasource, JPA e segredo JWT
    └── db/migration/
        └── V1__criar_tabelas_iniciais.sql  # Tabelas iniciais: servidor, periodo_aquisitivo, solicitacao_ferias
```

---

## 4. Segurança e Autenticação

- Todas as rotas exigem `Authorization: Bearer <token_jwt>`, exceto:
  - `OPTIONS /**` (CORS pre-flight)
  - `/api/v1/auth/**` (login e setup inicial)
- Perfis (`UserRole`): `ADMIN`, `CHEFIA`, `SERVIDOR`.
- O `TokenService` emite tokens HMAC256 com issuer `"API Controle de Ferias SEPLAG"`, `subject = login` (matrícula), claim `role` e expiração de **8 horas** (fuso `-03:00`).

---

## 5. Endpoints Principais

Base URL local: `http://localhost:8080`

### Autenticação (`/api/v1/auth`) — *Público*
| Método | Rota | Descrição |
| --- | --- | --- |
| `GET` | `/api/v1/auth/setup` | Rota provisória que cria o usuário admin padrão (`184.351-6` / `123456`, role `ADMIN`). |
| `POST` | `/api/v1/auth/login` | Autentica `{ login, senha }` e retorna `{ token, role, nome }`. |

### Servidores (`/api/v1/servidores`)
| Método | Rota | Descrição |
| --- | --- | --- |
| `GET` | `/api/v1/servidores` | Lista todos os servidores. |
| `POST` | `/api/v1/servidores` | Cadastra servidor (valida matrícula única; gera 1º período automaticamente para admitidos no ano atual). |
| `PUT` | `/api/v1/servidores/{id}` | Atualiza dados cadastrais (`nome`, `matricula`, `cargo`, `lotacao`). |
| `PUT` | `/api/v1/servidores/{id}/inativar` | Inativa servidor recebendo `{ motivo }`. |
| `PUT` | `/api/v1/servidores/{id}/reativar` | Reativa servidor. |
| `GET` | `/api/v1/servidores/{id}/periodos` | Lista períodos aquisitivos persistidos do servidor. |
| `GET` | `/api/v1/servidores/{id}/periodos-disponiveis` | Calcula/sincroniza períodos disponíveis considerando admissão, afastamentos e dias já gozados. |
| `POST` | `/api/v1/servidores/{id}/periodos-acumulados` | Cadastra período aquisitivo atrasado (`{ anoReferencia }`). |
| `POST` | `/api/v1/servidores/{id}/afastamentos` | Registra afastamento (`{ tipo, dataInicio, dataFim }`) e prorroga `dataFim` do período vigente. |
| `POST` | `/api/v1/servidores/{id}/mock-historico` | *(Temporário)* Gera histórico gozado simulado (`?anoInicio=&anoFim=`). |

### Períodos Aquisitivos e Ocorrências (`/api/v1/periodos`)
| Método | Rota | Descrição |
| --- | --- | --- |
| `GET` | `/api/v1/periodos` | Lista todos os períodos aquisitivos. |
| `POST` | `/api/v1/periodos/{periodoId}/suspender` | Suspende a contagem do ciclo (`{ dataEvento, numeroPbdoc, justificativa }`). |
| `POST` | `/api/v1/periodos/{periodoId}/retomar` | Retoma ciclo suspenso e recalcula a nova `dataFim`. |

### Férias, Solicitações e Alertas (`/api/v1`)
| Método | Rota | Descrição |
| --- | --- | --- |
| `POST` | `/api/v1/periodos/{periodoId}/solicitacoes` | Cria solicitação (`GOZO` ou `INDENIZACAO`, com suporte a `isRetroativo`), validando saldo, FIFO, Arts. 79/80 e choque de datas. |
| `GET` | `/api/v1/periodos/{periodoId}/solicitacoes` | Lista solicitações de um período aquisitivo. |
| `GET` | `/api/v1/solicitacoes` | Lista todas as solicitações de todos os servidores (painel geral do RH). |
| `PUT` | `/api/v1/solicitacoes/{id}/aprovar` | Aprova a solicitação (`status = "APROVADA"`). |
| `PUT` | `/api/v1/solicitacoes/{id}/rejeitar` | Rejeita a solicitação (`status = "REJEITADA"`) e devolve os dias ao saldo do período. |
| `PUT` | `/api/v1/solicitacoes/{id}/interromper` | Interrompe férias aprovadas em modalidade `GOZO` (Art. 81) e devolve o saldo não usufruído. |
| `GET` | `/api/v1/alertas-risco` | Retorna relatório de risco de vencimento/acúmulo (`VERMELHO` e `AMARELO`). |

---

## 6. Como Executar Localmente

### Pré-requisitos
- **JDK 25** instalado e configurado no `JAVA_HOME` / `PATH`
- **PostgreSQL** em execução em `localhost:5432`

### 1. Configurar o banco de dados
Crie um banco chamado `controle_ferias` no PostgreSQL local (ou ajuste `src/main/resources/application.properties`):

```sql
CREATE DATABASE controle_ferias;
```

Configuração padrão em `src/main/resources/application.properties`:
- `spring.datasource.url=jdbc:postgresql://localhost:5432/controle_ferias`
- `spring.datasource.username=postgres`
- `spring.datasource.password=admin`

### 2. Iniciar a aplicação
No diretório raiz do projeto:

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd spring-boot:run
```

**Linux / macOS:**
```bash
./mvnw spring-boot:run
```

A API ficará disponível em `http://localhost:8080`.

### 3. Primeiro acesso (ambiente local)
1. Crie o usuário administrador inicial:
   ```http
   GET http://localhost:8080/api/v1/auth/setup
   ```
2. Gere o token JWT:
   ```http
   POST http://localhost:8080/api/v1/auth/login
   Content-Type: application/json

   {
     "login": "184.351-6",
     "senha": "123456"
   }
   ```
3. Envie o token retornado no header `Authorization: Bearer <token>` nas demais chamadas.

### 4. Executar testes
```powershell
.\mvnw.cmd test
```
*(Em Linux/macOS: `./mvnw test`)*

> **Nota:** `ControleFeriasApiApplicationTests` usa `@SpringBootTest` e requer que o PostgreSQL configurado em `application.properties` esteja acessível.

---

## 7. Pontos de Atenção para Agentes

- **Rotas duplicadas de aprovação/rejeição:** `FeriasController` expõe `/api/v1/solicitacoes/{id}/aprovar|rejeitar` (via `FeriasService`, usando status `APROVADA`/`REJEITADA` e devolvendo saldo na rejeição). `PeriodoAquisitivoController` também possui `/api/v1/periodos/solicitacoes/{id}/aprovar|rejeitar`, que altera status diretamente para `APROVADO`/`REJEITADO` no repositório **sem** devolver saldo. Prefira `FeriasController`/`FeriasService` e tenha cuidado ao alterar esses contratos.
- **Migrações Flyway vs. Hibernate:** Existe apenas `V1__criar_tabelas_iniciais.sql`; tabelas/colunas mais recentes (`usuarios`, `afastamento`, `ocorrencia_periodo_aquisitivo`, `modalidade`, `data_admissao`, etc.) são gerenciadas atualmente por `spring.jpa.hibernate.ddl-auto=update`. Ao evoluir o schema para produção, criar novas migrações Flyway (`V2__...`) e mudar `ddl-auto` para `validate`.
- **Regras estatutárias críticas em `FeriasService`:**
  - Trava **FIFO**: não permite solicitar férias em período mais recente havendo saldo em período anterior.
  - **Art. 79**: exige 12 meses de aquisição e respeita limite de acumulação (24 meses), com bypass controlado por `isRetroativo`.
  - **Art. 80**: servidores com `operadorRaioX = true` só podem solicitar exatamente `20` dias.
  - **Art. 81**: interrupção só é permitida para solicitações `APROVADA` na modalidade `GOZO` ainda não finalizadas.
- **Credenciais e rotas provisórias:** `api.security.token.secret`, credenciais do banco e as rotas `/api/v1/auth/setup` e `/api/v1/servidores/{id}/mock-historico` existem para desenvolvimento local e devem ser externalizadas/removidas antes de produção.
