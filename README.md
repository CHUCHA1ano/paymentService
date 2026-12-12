# paymentService

Payment service of jACApp. It accepts payments for orders, calls an external
random-number API to decide the outcome, stores the payment in MongoDB and
publishes a `CREATE_PAYMENT` event that `orderService` consumes.

```
client ──JWT──> apiGateway ──> paymentService ──> MongoDB
                                     │  ▲
                             random  │  │ internal API (X-Internal-Api-Key)
                                     ▼  │
                              random.org  orderService ──> PostgreSQL
                                     │
                                     └──Kafka──> orderService (CREATE_PAYMENT)
```

## Endpoints

All endpoints require a Bearer JWT from the `jacapp` realm with the
`jacapp-api` audience. `user_id` and `role` claims are used for ownership and
`ADMIN` checks.

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/api/payments` | Create a payment. Optional `Idempotency-Key` header. `201` for a new payment, `200` for an idempotent replay. |
| `GET` | `/api/payments` | List payments. Filters: `userId`, `orderId`, `status`. |
| `GET` | `/api/payments/{id}` | Get one payment (owner or `ADMIN`). |
| `GET` | `/api/payments/total?from=&to=` | Sum of the current user's `SUCCESS` payments in the range. |
| `GET` | `/api/payments/total/all?from=&to=` | Same, across all users (`ADMIN` only). |
| `GET` | `/actuator/health` | Liveness/readiness probe. |
| `GET` | `/api-docs`, `/swagger-ui.html` | OpenAPI docs (disable in production). |

### Payment creation rules

1. The order must exist in `orderService` (`404` otherwise).
2. It must belong to the authenticated user (`403` otherwise; also used when
   the order owner is deactivated).
3. It must be in status `NEW` (`409` otherwise).
4. `paymentAmount` must equal the order's `totalPrice` (`409` otherwise).
5. The external random API is called after validation: **even → `SUCCESS`**,
   **odd → `FAILED`**. A failed payment is still stored because it is a valid
   business outcome.
6. Only one payment per order is allowed (unique index on `order_id`). Replaying
   the same request returns the original payment; a different amount is `409`.

### Idempotency

Send `Idempotency-Key: <value>` (max 255 chars). Keys are scoped to the user.
A replay with the same key and same order/amount returns the original payment.
Reusing a key for a different order/amount is `409`. The key is stored together
with the payment, and a partial unique index enforces it at the database level.

### Totals

`/total` and `/total/all` count only `SUCCESS` payments: `FAILED` attempts did
not charge the user and must not inflate the sum.

## Event contract

`paymentService` publishes one JSON event per stored payment to the
`create-payment` topic, keyed by `orderId`:

```json
{
  "eventType": "CREATE_PAYMENT",
  "eventId": "…",
  "paymentId": "…",
  "orderId": "…",
  "userId": "…",
  "status": "SUCCESS",
  "paymentAmount": 10.00,
  "timestamp": "2026-12-01T10:00:00Z",
  "eventVersion": "1.0"
}
```

`orderService` ignores other event types and unknown versions. Delivery is
best-effort: the payment is persisted first, then the event is sent
asynchronously. If Kafka is unavailable the payment is still returned to the
client; the error is logged. `eventId` is derived from the payment id, so every
retry of the same payment carries the same id and consumers can deduplicate on
it.

The topic is declared with `KafkaAdmin`, but Kafka does **not** change the
configuration of an existing topic: `partitions`, `replication factor` and
`retention.ms` are applied only when the topic is first created. Change an
existing topic explicitly (for example with `kafka-configs.sh`) before relying
on a new retention value.

## Persistence

MongoDB with Liquibase changelogs (`src/main/resources/db/changelog`). The
migrations run during context refresh, **before** the web server starts
accepting requests, so a request can never hit a collection without its
indexes. Collections: `payments` (unique `order_id`, partial unique
`user_id + idempotency_key`, timestamp/status indexes).

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `MONGODB_URI` | `mongodb://localhost:27017/paymentdb` | Full Mongo URI (local/tests). |
| `MONGODB_HOST` / `MONGODB_PORT` | `mongo` / `27017` | Docker: URI is built in Java. |
| `MONGODB_USERNAME` / `MONGODB_PASSWORD` | `root` / — | Docker credentials; **percent-encoded automatically**, so `@ : / %` are safe. **When `MONGODB_PASSWORD` is set it wins over `MONGODB_URI`** — the processor rebuilds the URI from the discrete variables. |
| `MONGODB_DATABASE` | `paymentdb` | Database name in the Docker profile. |
| `MONGODB_AUTH_DATABASE` | `admin` | Authentication database. |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers. |
| `KAFKA_CREATE_PAYMENT_PARTITIONS` | `1` | Topic partitions. |
| `KAFKA_CREATE_PAYMENT_REPLICAS` | `1` | Topic replication factor (use 3 in production). |
| `KAFKA_CREATE_PAYMENT_RETENTION_MS` | `604800000` | 7-day topic retention. |
| `KEYCLOAK_JWK_SET_URI` | local Keycloak | JWK set used to verify signatures. |
| `JWT_ISSUER_URI` | `http://localhost:8180/realms/jacapp` | Required `iss` claim. |
| `JWT_AUDIENCE` | `jacapp-api` | Required `aud` claim. |
| `ORDER_SERVICE_URL` | `http://localhost:8082` | Internal orderService API. |
| `INTERNAL_API_KEY` | — (required) | Sent as `X-Internal-Api-Key`. |
| `RANDOM_API_URL` | random.org | Random number source. |
| `SPRINGDOC_ENABLED` | `true` locally, `false` in the docker profile | Swagger/OpenAPI. |

`Idempotency-Key` is optional; the service is still safe without it because
only one payment per order can exist.

## Run locally

```bash
# full stack (recommended)
cd ../infra && docker compose up --build -d
# gateway: http://localhost:8080

# paymentService alone (MongoDB + Kafka + the app)
cd paymentService
cp .env.example .env   # fill MONGO_PASSWORD and INTERNAL_API_KEY
docker compose up --build -d
```

The keycloak realm must be re-imported after changing
`authService/realm/jacapp-realm.json` (`docker compose down -v`).

## Tests

```bash
./mvnw test     # unit tests (surefire)
./mvnw verify   # unit + integration (Testcontainers MongoDB/Kafka, WireMock)
```

Integration tests start real MongoDB and Kafka containers, so Docker must be
running. JaCoCo produces a coverage report in `target/site/jacoco`.

## Error handling

- The internal orderService call maps `404` to `404`, `403` to `403` and any
  other failure to `502`.
- The random API failure is reported as `502`.
- Actuator exposes `health` and `info`.
- Errors are returned as `{timestamp, status, error}`; internal details stay in
  the logs.
