# Credit Workflow

A practical study project about a credit application workflow, built to explore Java, Spring Boot, hexagonal architecture, relational persistence, testing, and messaging in a financial domain.

> **Current status:** Phases 1 to 6 are complete. The application includes the domain and use cases, GraphQL and REST APIs, a server-side web screen with Thymeleaf, PostgreSQL persistence with JPA and Flyway, the Outbox pattern with Kafka, and a Docker Compose setup in which a Spring Cloud Gateway is the single entry point. On every push to `main`, CI publishes both Docker images to GitHub Container Registry.

## Goal

The goal is to learn and practice, incrementally, how to build a backend for managing credit applications. This project is not presented as a production-ready solution; it is a learning environment for applying TDD, hexagonal architecture, GraphQL, PostgreSQL, database migrations, integration testing, and messaging.

## Project status

### Phase 1: pure domain with TDD

- `Proposta` validates the amount and term and maintains its current state.
- `StatusProposta` centralizes the allowed state transitions.
- Invalid transitions throw `TransicaoInvalidaException`.
- Rejection and cancellation require a reason.
- State changes are recorded as `MudancaDeStatus` in the proposal instance.
- Tests cover validations, allowed and invalid transitions, and final states.

### Phase 2: application and GraphQL API

- `PropostaService` implements creation, retrieval, listing, and state transitions.
- `PropostaRepository` defines the outbound persistence port.
- The GraphQL API exposes queries and mutations for proposals; GraphiQL is enabled.
- GraphQL error handling maps invalid business rules to `BAD_REQUEST`, missing proposals to `NOT_FOUND`, and concurrent modifications to a custom `CONFLITO` classification.

### Phase 3: PostgreSQL and persistence

- The JPA adapter implements `PropostaRepository` and persists proposals in PostgreSQL.
- Flyway applies SQL migrations with database constraints and indexes.
- GraphQL uses PostgreSQL persistence instead of in-memory storage.
- Integration tests verify persistence using PostgreSQL through Testcontainers; they are skipped when Docker is unavailable.

### Optimistic locking

- Two requests can read the same proposal and both decide a valid transition, for example an analyst approving it while the customer cancels it. Without protection, the last write silently overwrites the first one (a lost update).
- `Proposta` carries a `versao` (version) that is read with it. The JPA entity maps the `versao` column (Flyway migration `V3`) with `@Version`, so every update runs `UPDATE ... WHERE id = ? AND versao = ?` and increments the version. Zero affected rows means another operation changed the proposal first.
- The JPA adapter uses `saveAndFlush`, so the conflict is detected inside the adapter, and translates Spring's `ObjectOptimisticLockingFailureException` into the application's `PropostaDesatualizadaException`. The domain and the use cases never see JPA exceptions, and `PropostaService` did not change.
- GraphQL returns this error with the `CONFLITO` classification: the client should reload the proposal and decide again.
- Because the version is a wrapper type, a new proposal has a `null` version and Spring Data persists it with a single `INSERT`, instead of the `SELECT` + `INSERT` that `merge` requires for entities with assigned identifiers.
- The in-memory repository mirrors these rules (it stores copies and checks versions), so the race is reproduced deterministically in fast unit tests; the PostgreSQL behavior is covered by Testcontainers integration tests in CI.

### Keyset pagination

- `propostas(depoisDe: ID, limite: Int)` returns one page of proposals in creation order. `depoisDe` is the id of the last proposal of the previous page (the cursor); `limite` defaults to 20 and must be between 1 and 100. Both arguments are optional, so existing clients keep working, but they now receive the first 20 proposals instead of the whole table.
- Pages use keyset (seek) pagination instead of `OFFSET`: `WHERE (criada_em, id) > (SELECT criada_em, id FROM proposta WHERE id = :depoisDe) ORDER BY criada_em, id LIMIT :limite`, backed by the `(criada_em, id)` index from Flyway migration `V4`. `OFFSET` makes PostgreSQL read and discard every row before the requested page; keyset seeks the cursor in the index, so a deep page costs the same as the first one, and rows inserted between requests do not shift the pages.
- The `id` breaks ties: `criada_em` defaults to `now()`, which is the start time of the transaction, so every proposal inserted in the same transaction gets the same timestamp. A cursor based on the timestamp alone would skip or repeat proposals.
- The JPA adapter uses two native queries (first page and next page) instead of one query with `:depoisDe IS NULL`, because the PostgreSQL driver cannot infer the type of a null parameter. An unknown cursor returns an empty page.
- Use case tests run against the in-memory repository, which keeps insertion order like the immutable `criada_em`, and cover the default and maximum limits, the cursor, and unknown cursors. Testcontainers tests cover the SQL, including the timestamp tie, in CI.

### REST API alongside GraphQL

- A second inbound adapter, `adapters/in/rest`, exposes the same use cases over REST with Spring MVC. The domain, `PropostaService`, and the GraphQL adapter did not change: each adapter only translates its protocol to the same application service.
- State transitions are actions, not a `PATCH` of the status field: `POST /api/propostas/{id}/envio-para-analise`, `/pedido-de-documentos`, `/aprovacao`, `/reprovacao`, and `/cancelamento` (the last two require a `motivo`). Each action keeps its intent and can be authorized on its own.
- Creating a proposal returns `201 Created` with a `Location` header. `GET /api/propostas` uses the same keyset pagination as GraphQL, through the `depoisDe` and `limite` query parameters.
- Errors follow RFC 9457 (`application/problem+json`): `404` for a missing proposal; `409` when the action is not allowed in the current state or another operation changed the proposal first, with two distinct problem types documented in [docs/problemas.md](docs/problemas.md); `422` for well-formed but invalid data; and `400` for malformed requests, which Spring Boot reports in the same format. Spring Boot's handler runs before the application's one, so a malformed UUID is never reported as invalid data.
- Money is returned as a JSON string in plain notation (`"1500.50"`, never `1E+3`) and accepted as a string or a number, always parsed as an exact `BigDecimal`. The GraphQL endpoint reads requests with the same Jackson configuration, so GraphQL variables sent as JSON numbers also reach the `Decimal` scalar as exact decimals instead of `Double` values.
- REST adapter tests use `@WebMvcTest` and MockMvc with a Mockito mock of `PropostaService`, so they run without a database. OpenAPI documentation and Swagger UI are generated by springdoc-openapi.

### Web screen with Thymeleaf

- A third inbound adapter, `adapters/in/web`, renders a server-side screen with Spring MVC and Thymeleaf at `/propostas`: a paginated list with one button per allowed transition, a proposal detail page, and a form to create proposals. The domain, `PropostaService`, the GraphQL and REST adapters, and the persistence adapter did not change.
- The screen has its own view model (`PropostaView`) and form object (`NovaPropostaForm`) and does not reuse the GraphQL payload or the REST records. Business rules stay in the domain: the form only converts text to `BigDecimal` and integers, and domain errors are shown on the form with HTTP 422.
- Every POST follows Post/Redirect/Get: success and business errors (including a proposal changed by another operation) become flash messages after a redirect, so refreshing the page never resubmits a credit decision. Transitions are POST actions with the same names as the REST API (`envio-para-analise`, `aprovacao`, `reprovacao`...), never a generic status update.
- Money is shown in Brazilian format (`R$ 1.500,50`) with `#numbers.formatDecimal`, regardless of the browser language; status labels come from `messages.properties`; layout pieces and components are Thymeleaf fragments.
- Missing proposals and malformed ids render HTML error pages (404 and 400) through a `@ControllerAdvice` restricted to the screen's package and ordered before Spring Boot's global problem details handler, so a browser never receives JSON. JavaScript is optional: it only asks for confirmation before final decisions and prevents double submissions.
- The gateway also routes the screen (`/`, `/propostas/**`, `/css/**`, `/js/**`). Flash messages live in the HTTP session, so with more than one application replica they need sticky sessions or Spring Session.
- The managed Thymeleaf version is overridden to 3.1.5 because the version managed by Spring Boot 3.5.6 is affected by critical CVEs.

### Contract aggregate

- A `Contrato` (credit contract) is generated from an approved proposal and has its own lifecycle and state machine.
- `Contrato` is a separate aggregate that references the proposal by id (`propostaId`), not by object. The JPA entity maps `proposta_id` as a plain UUID column, with no `@ManyToOne`, so loading a contract never loads a proposal, and changing a contract never changes one.
- The contract copies the approved amount and term, so what the customer signs cannot be changed by later updates elsewhere.
- `ContratoService.gerarPara` is idempotent: if the proposal already has a contract, the existing one is returned. The Kafka consumer planned for the Outbox phase relies on this, because messages can be delivered more than once. The `UNIQUE (proposta_id)` constraint in Flyway migration `V5` is the final guarantee of one contract per proposal.
- `TransicaoInvalidaException` now accepts any enum, so both state machines share it.
- The JPA adapter follows the same optimistic locking design as proposals (`@Version`, `saveAndFlush`, and translation to `ContratoDesatualizadoException`, exposed as `CONFLITO` in GraphQL).

### N+1 queries and batch loading

- GraphQL resolves `Proposta.contrato` for each proposal in a response. A naive `@SchemaMapping` resolver ran one SQL query per proposal: a page of 100 proposals cost 1 + 100 statements, visible with `logging.level.org.hibernate.SQL=DEBUG`.
- The field is now resolved with `@BatchMapping`, backed by a `DataLoader`: the contracts of the whole page are loaded with a single `SELECT ... WHERE proposta_id IN (...)`, so any page costs 2 statements. The page size is capped at 100, so the `IN` list never exceeds 100 ids.
- A GraphQL slice test fails if contracts are fetched one proposal at a time, and a Testcontainers test uses Hibernate statistics to assert that the batch lookup issues a single SQL statement.

### Phase 5: Outbox and Kafka

- Every use case that changes state runs in a single database transaction through the `Transacao` port, implemented with Spring's `TransactionTemplate` (`TransacaoSpring`). The application layer still has no Spring annotations.
- `Proposta.retirarEventos()` hands over the pending domain events exactly once. In the same transaction that updates the proposal, `OutboxPublicadorDeEventos` inserts one row per event into `outbox_evento` (Flyway `V6`, `payload` stored as `jsonb`). There is no dual write: the new status and its events are committed together, or not at all.
- `OutboxRelay` reads pending rows in batches with `SELECT ... FOR UPDATE SKIP LOCKED`, so concurrent instances never pick the same row and never wait for each other. It publishes them to the `propostas.status-alterado` topic (3 partitions) with the proposal id as the key, so all events of a proposal land on the same partition, in order, and then sets `publicado_em`. A failed send increments `tentativas` and stops the batch, which keeps the order.
- Delivery is at least once, so the consumer is idempotent. `PropostaAprovadaListener` (consumer group `workflow-contratos`) generates the contract when a proposal is approved: an inbox table (`evento_processado`, Flyway `V7`) skips events that were already processed, in the same transaction as the contract, and `ContratoService.gerarPara` returns the existing contract, backed by `UNIQUE (proposta_id)`.
- The relay and the consumer are off by default (`OUTBOX_RELAY`, `KAFKA_LISTENERS`), so the application still starts without Kafka. Business transactions never depend on Kafka: while it is down, events wait in the outbox.

```mermaid
sequenceDiagram
    participant C as GraphQL or REST client
    participant S as PropostaService
    participant DB as PostgreSQL
    participant R as OutboxRelay
    participant K as Kafka topic
    participant L as PropostaAprovadaListener

    C->>S: aprovarProposta(id)
    Note over S,DB: one transaction
    S->>DB: UPDATE proposta ... WHERE versao = ?
    S->>DB: INSERT INTO outbox_evento
    S-->>C: APROVADA
    loop every second
        R->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        R->>K: send(key = proposal id, header eventoId)
        R->>DB: UPDATE outbox_evento SET publicado_em = now()
    end
    K->>L: propostas.status-alterado (para = APROVADA)
    Note over L,DB: one transaction
    L->>DB: INSERT INTO evento_processado ON CONFLICT DO NOTHING
    L->>DB: INSERT INTO contrato (only if the proposal has none)
```

### Phase 6: Docker Compose and API gateway

- The application is packaged by a multi-stage `Dockerfile`: Maven and the JDK exist only in the build stage; the runtime image has the Temurin 21 JRE, the Spring Boot layers (dependencies first, application code last), and a non-root user. The heap size follows the container memory limit (`-XX:MaxRAMPercentage`).
- `compose.yaml` starts PostgreSQL, Kafka, the application, and the gateway with one command. Services start in order using health checks (`pg_isready`, the Kafka API, and Spring Boot Actuator `/actuator/health`).
- The gateway (`gateway/`) is a separate Spring Boot project built with Spring Cloud Gateway (WebFlux). It is the only service with a published port (8080); the application is reachable only inside the Compose network.
- Cross-cutting concerns live in the gateway: every request gets an `X-Request-Id` (generated, or validated and propagated) that is sent to the application, returned to the client, and logged; a Resilience4j circuit breaker with timeouts answers `503 Service Unavailable` as an RFC 9457 problem detail with `Retry-After` when the application is down or slow.
- The gateway forwards `X-Forwarded-*` headers only from trusted proxies (`spring.cloud.gateway.server.webflux.trusted-proxies`), and the application honors them (`server.forward-headers-strategy=framework`), so redirects and `Location` headers point to the public address instead of `app:8080`.
- CI also runs the gateway tests and builds both Docker images.

### Continuous delivery

- On every push to `main`, after the tests and the image build pass, CI publishes both images to GitHub Container Registry: `ghcr.io/lfvh/workflow-credito-app` and `ghcr.io/lfvh/workflow-credito-gateway`.
- Each image is tagged with its commit (`sha-<7 characters>`) and with `latest`. OCI labels record the source repository and the exact revision, so a running container can be traced back to a commit.
- The publish job is the only one with `packages: write`. It authenticates with the short-lived `GITHUB_TOKEN` that GitHub Actions creates for each run (no stored secrets) and never runs for pull requests.

## State machine

| Current state | Allowed next states |
| --- | --- |
| `RASCUNHO` | `EM_ANALISE`, `CANCELADA` |
| `EM_ANALISE` | `PENDENTE_DOCUMENTOS`, `APROVADA`, `REPROVADA`, `CANCELADA` |
| `PENDENTE_DOCUMENTOS` | `EM_ANALISE`, `CANCELADA` |
| `APROVADA` | None (final) |
| `REPROVADA` | None (final) |
| `CANCELADA` | None (final) |

Contract (`Contrato`), created from an approved proposal:

| Current state | Allowed next states |
| --- | --- |
| `GERADO` | `ASSINADO`, `CANCELADO` |
| `ASSINADO` | `ATIVO`, `CANCELADO` |
| `ATIVO` | `LIQUIDADO` |
| `LIQUIDADO` | None (final) |
| `CANCELADO` | None (final) |

An active contract cannot be cancelled: the money has already been disbursed, so it can only be settled (`LIQUIDADO`). Cancelling requires a reason.

## Containers

```mermaid
flowchart LR
    client(["Client<br/>browser, curl, front end"])
    subgraph compose["Docker Compose network"]
        gateway["gateway<br/>Spring Cloud Gateway<br/>X-Request-Id, circuit breaker"]
        app["app<br/>Spring Boot<br/>GraphQL, REST, outbox relay, consumer"]
        postgres[("postgres<br/>PostgreSQL 16")]
        kafka[["kafka<br/>Apache Kafka, KRaft"]]
    end
    client -- "localhost:8080 (only published port)" --> gateway
    gateway -- "http://app:8080" --> app
    app -- "JDBC postgres:5432" --> postgres
    app -- "kafka:29092" --> kafka
```

Only the gateway publishes a port. PostgreSQL and Kafka publish ports bound to `127.0.0.1`, for local inspection only.

### Why Spring Cloud Gateway instead of Kong

Kong is a strong choice for polyglot platforms (Nginx-based, a large plugin ecosystem, an admin API). Here the gateway stays in the same stack as the application: Java 21, Spring Boot, Maven, and the same CI, with filters written in Java and tested with JUnit and `WebTestClient` (including the fallback with the backend down), without a separate plugin language or a database for the gateway.

## Architecture and structure

The domain core does not depend on Spring. The application depends on the `PropostaRepository` port; the adapters implement three inbound adapters, the GraphQL API, a REST API, and a server-side web screen with Thymeleaf, and the JPA/PostgreSQL outbound adapter. Flyway manages schema evolution. State changes leave the application as events: the use cases depend on the `Transacao` and `PublicadorDeEventos` ports, an outbound adapter writes the events to an outbox table in the same transaction, a relay publishes them to Kafka, and an inbound Kafka adapter generates contracts.

```text
src/main/java/br/com/luiz/workflow/
|-- domain/
|   |-- Proposta.java                    # Aggregate entity and business rules
|   |-- StatusProposta.java              # States and allowed transitions
|   |-- Contrato.java                    # Contract aggregate, generated from an approved proposal
|   |-- StatusContrato.java              # Contract states and allowed transitions
|   |-- MudancaDeStatus.java             # State change record
|   `-- TransicaoInvalidaException.java
|-- application/
|   |-- PropostaService.java             # Use cases
|   |-- ContratoService.java             # Contract use cases (idempotent generation)
|   |-- PropostaNaoEncontradaException.java
|   |-- port/out/PropostaRepository.java  # Persistence port
|   `-- port/out/ContratoRepository.java  # Contract persistence port
|-- adapters/
|   |-- in/graphql/                      # GraphQL API and payloads
|   |-- in/rest/                         # REST API, request/response records, RFC 9457 errors
|   |-- in/web/                          # Server-side screen (Spring MVC + Thymeleaf)
|   |-- in/messaging/                    # Kafka consumer that generates contracts
|   |-- out/outbox/                      # Transactional outbox, message format, and Kafka relay
|   `-- out/persistence/                 # JPA adapter and entities
|-- config/BeansConfig.java              # Dependency wiring
`-- WorkflowApplication.java

src/main/resources/
|-- graphql/schema.graphqls              # API contract
|-- db/migration/                        # Flyway migrations
|-- templates/                           # Thymeleaf pages and fragments
|-- static/                              # CSS and JavaScript for the web screen
|-- messages.properties                  # Status labels and form messages
`-- application.properties               # GraphiQL, PostgreSQL, Kafka and session settings

src/test/java/br/com/luiz/workflow/
|-- domain/                              # Business rule and transition tests
|-- application/                         # Use case tests
|-- adapters/in/rest/                    # REST adapter tests with MockMvc
|-- adapters/in/web/                     # Web screen tests with MockMvc
|-- adapters/in/messaging/               # Kafka consumer tests (Mockito, no Kafka needed)
|-- adapters/out/outbox/                 # Outbox adapter tests (PostgreSQL via Testcontainers)
|-- FluxoOutboxKafkaTest.java            # End-to-end outbox, Kafka, and consumer test
`-- adapters/out/persistence/            # JPA/PostgreSQL integration tests

gateway/                                 # API gateway: separate Spring Boot project
|-- pom.xml
|-- Dockerfile
`-- src/main/java/br/com/luiz/gateway/
    |-- GatewayApplication.java
    |-- CorrelationIdFilter.java         # X-Request-Id: generate or propagate, and log
    `-- FallbackController.java          # 503 problem detail when the application is down
Dockerfile                               # Multi-stage image of the application
compose.yaml                             # postgres, kafka, app, gateway
```

## Requirements

- Java 21
- Maven 3.6.3 or later
- PostgreSQL to run the application (`localhost:5432` by default, database `workflow_db`)
- Docker, only for the Kafka flow and the Testcontainers tests. GitHub Codespaces (configured in `.devcontainer/`) and GitHub Actions provide it. Without Docker, those tests are skipped and the application still runs, without Kafka.
- Docker with Compose v2 to run the whole system (for example, in GitHub Codespaces with the dev container in `.devcontainer/`)

The port and credentials can be configured through the `DB_PORT`, `DB_USER` and `DB_PASSWORD` environment variables; the port defaults to `5432`, and the user and password default to `postgres`. Flyway migrations are applied when the application starts.

## Run

From the project root:

```bash
mvn spring-boot:run
```

Once the application is running, open:

- Web screen: `http://localhost:8080/propostas`
- GraphiQL: `http://localhost:8080/graphiql`
- GraphQL endpoint: `http://localhost:8080/graphql`
- REST API: `http://localhost:8080/api/propostas`
- Swagger UI: `http://localhost:8080/swagger-ui.html`

### Run with Kafka (GitHub Codespaces or any machine with Docker)

`compose.yaml` starts PostgreSQL (port 5432) and a single-node Kafka in KRaft mode (port 9092). The outbox relay and the Kafka consumer are switched on with environment variables:

```bash
docker compose up -d --wait postgres kafka
OUTBOX_RELAY=true KAFKA_LISTENERS=true mvn spring-boot:run
```

Approve a proposal and the Kafka consumer generates its contract. To read the topic:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic propostas.status-alterado --from-beginning \
  --property print.key=true --property print.headers=true
```

## Run with Docker Compose

```bash
docker compose up --build --wait
docker compose ps
```

Everything goes through the gateway on port 8080:

- Web screen: `http://localhost:8080/propostas`
- GraphiQL: `http://localhost:8080/graphiql?path=/graphql`
- GraphQL endpoint: `http://localhost:8080/graphql`
- REST API: `http://localhost:8080/api/propostas`

Stop with `docker compose down` (add `-v` to also delete the PostgreSQL volume).

### Run the published images (no build)

```bash
docker compose pull app gateway
docker compose up -d --no-build --wait
```

To run a specific version, use its commit tag: `IMAGE_TAG=sha-1a2b3c4 docker compose pull app gateway`, then `IMAGE_TAG=sha-1a2b3c4 docker compose up -d --no-build --wait`.

## GraphQL operations

Create a proposal:

```graphql
mutation {
  criarProposta(valor: 5000.00, prazoMeses: 12) {
    id
    valor
    prazoMeses
    status
    transicoesPossiveis
  }
}
```

List proposals (one page at a time, in creation order):

```graphql
query {
  propostas(limite: 20) {
    id
    valor
    status
    motivo
    transicoesPossiveis
  }
}
```

To fetch the next page, pass the `id` of the last proposal you received as `depoisDe`, for example `propostas(depoisDe: "00000000-0000-0000-0000-000000000000", limite: 20)`. Both arguments are optional: `limite` defaults to 20 and must be between 1 and 100. An empty list means there are no more proposals.

Submit a proposal for review (replace the UUID):

```graphql
mutation {
  enviarParaAnalise(id: "00000000-0000-0000-0000-000000000000") {
    id
    status
  }
}
```

Cancel a proposal (a reason is required):

```graphql
mutation {
  cancelarProposta(id: "00000000-0000-0000-0000-000000000000", motivo: "Customer withdrew the request") {
    id
    status
    motivo
  }
}
```

Other available mutations are `pedirDocumentos`, `aprovarProposta`, and `reprovarProposta`, which also requires `motivo`. Transitions follow the domain state machine, so requests that are invalid for the current state return a business rule error.

Generate the contract of an approved proposal (idempotent: calling it again returns the same contract):

```graphql
mutation {
  gerarContrato(propostaId: "00000000-0000-0000-0000-000000000000") {
    id
    status
    valor
    transicoesPossiveis
  }
}
```

List proposals with their contracts (contracts are batch-loaded with one SQL query per page):

```graphql
query {
  propostas(limite: 20) {
    id
    status
    contrato {
      status
    }
  }
}
```

Other contract mutations are `assinarContrato`, `ativarContrato`, `liquidarContrato`, and `cancelarContrato`, which requires `motivo`.

## REST operations

Create a proposal. The amount is sent and returned as a string:

```bash
curl -i -X POST http://localhost:8080/api/propostas \
  -H "Content-Type: application/json" \
  -d '{"valor": "1500.50", "prazoMeses": 12}'
```

The response is `201 Created`, with a `Location` header that points to the new proposal.

Submit it for review, then reject it with a reason (replace the UUID):

```bash
curl -X POST http://localhost:8080/api/propostas/00000000-0000-0000-0000-000000000000/envio-para-analise
curl -X POST http://localhost:8080/api/propostas/00000000-0000-0000-0000-000000000000/reprovacao \
  -H "Content-Type: application/json" \
  -d '{"motivo": "Insufficient income"}'
```

| Method and path | Use case |
| --- | --- |
| `POST /api/propostas` | Create a proposal |
| `GET /api/propostas/{id}` | Get a proposal |
| `GET /api/propostas?depoisDe={id}&limite={n}` | List proposals, one page at a time |
| `POST /api/propostas/{id}/envio-para-analise` | Submit for review |
| `POST /api/propostas/{id}/pedido-de-documentos` | Request documents |
| `POST /api/propostas/{id}/aprovacao` | Approve |
| `POST /api/propostas/{id}/reprovacao` | Reject (body: `motivo`) |
| `POST /api/propostas/{id}/cancelamento` | Cancel (body: `motivo`) |

## Tests

Run the test suite:

```bash
mvn test
```

Persistence integration tests use Testcontainers. In environments without Docker, this test class is skipped by its configuration; domain and application tests remain available.

REST adapter tests (`PropostaRestControllerTest`) use `@WebMvcTest`, MockMvc, and a Mockito mock of `PropostaService`. They check HTTP status codes, the `Location` header, money serialized as text, and RFC 9457 problem details, and they need neither a database nor Docker.

Web screen tests (`PropostaTelaControllerTest`) use `@WebMvcTest`, MockMvc, and a Mockito mock of `PropostaService`. MockMvc renders the Thymeleaf templates, so the tests check view names, model attributes, redirects, flash messages, status codes, and the rendered HTML without a browser or a database.

Outbox and messaging tests:

- `PropostaServiceTest` uses in-memory fakes of the `Transacao` and `PublicadorDeEventos` ports to check that each change is published once, in order, after the proposal is saved, and inside the transaction.
- `PropostaAprovadaListenerTest` checks the Kafka consumer's translation with a Mockito mock, including unknown fields, unknown statuses, and redelivered events.
- `FluxoOutboxKafkaTest` (`@SpringBootTest` with PostgreSQL and Kafka through Testcontainers, plus Awaitility) checks the whole flow: the outbox row written in the same transaction, the rollback of the proposal and its outbox row together, the relay publishing with the proposal id as the key and an `eventoId` header, the consumer generating the contract, and the inbox ignoring a redelivered event.

Gateway tests do not need Docker (a JDK HTTP server plays the application): `mvn -f gateway/pom.xml test`.

## Next steps

Optional extensions:

1. Rate limiting with Redis and JWT validation at the gateway.
2. Kubernetes with kind (liveness and readiness probes from Spring Boot Actuator).
3. LocalStack (SQS or S3).
4. Continuous deployment: deploy the published images to an environment automatically.
