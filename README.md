# Pitch Booking

Backend for booking football pitches in Bishkek. Players find free time and book it, owners manage pitches,
opening hours and bookings, administrators moderate pitches and users.

The central guarantee: **two active bookings of one pitch never overlap, even under concurrent requests.**
It is enforced by PostgreSQL, not by application code.

## Live demo

- Website: https://pitch-booking-kg.vercel.app
- Swagger UI: https://pitch-booking-7x7f.onrender.com/swagger-ui/index.html

The demo runs on free hosting, so the first request after a period of inactivity can take up to 4 minutes.
It runs without RabbitMQ, Redis and the notification service: bookings work, but notifications are not delivered.
The [quick start](#quick-start) launches the complete system. The website is a separate project that uses this API;
its source is not part of this repository. All pitches in the demo are fictional.

## Features

- Pitch catalogue with filters, sorting and pagination; free slots per day
- Weekly opening hours in the pitch's own time zone, including hours that cross midnight
- Bookings with a price fixed at creation, a 15-minute confirmation window, confirmation and cancellation
- `Idempotency-Key` support for safe client retries
- JWT access tokens, rotating refresh tokens with reuse detection, role and ownership checks
- Pitch moderation and user blocking
- Telegram notifications through a transactional outbox, RabbitMQ and a separate service

## Technology stack

Java 21, Spring Boot 4.2 (Web MVC, Validation, Data JPA, Security, Actuator, Cache, AMQP), PostgreSQL 17, Flyway,
Redis 8, RabbitMQ 4, springdoc-openapi, Docker Compose, Nginx, GitHub Actions.
Tests: JUnit 5, AssertJ, Mockito, MockMvc, Testcontainers. Load tests: k6.

## Quick start

Docker is the only requirement.

```bash
./scripts/init-env.sh && docker compose up --build
```

The script creates `.env` with random secrets. It never overwrites an existing file.

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Administrator credentials: `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env`

## Architecture

A modular monolith plus one worker service.

```mermaid
flowchart LR
    Client --> Nginx --> App[booking-app]
    App --> PG[(PostgreSQL)]
    App -. search cache .-> Redis[(Redis)]
    App -- outbox publisher --> MQ[[RabbitMQ]]
    MQ --> NS[notification-service]
    NS --> TG[Telegram Bot API]
    NS --> PG
```

| Package | Responsibility |
|---|---|
| `auth` | Registration, login, JWT, refresh tokens, security configuration |
| `user` | Accounts, roles, administration |
| `pitch` | Pitches, opening hours, search, moderation |
| `booking` | Booking rules, statuses, availability, expiration, booking events |
| `common` | Error handling, pagination, time ranges, outbox |

Controllers work with DTO records only. Business rules live in services and entities, and the clock is injected.
`notification-service` has its own database schema and its own copy of the event contract.
Redis and RabbitMQ are optional at runtime: without them bookings still work, searches go to PostgreSQL and
events wait in the outbox.

### Database schema

```mermaid
erDiagram
    users ||--o{ pitches : owns
    users ||--o{ bookings : makes
    users ||--o{ refresh_tokens : has
    pitches ||--o{ pitch_opening_hours : has
    pitches ||--o{ bookings : receives
    bookings {
        bigint id PK
        bigint pitch_id FK
        bigint player_id FK
        timestamptz start_at
        timestamptz end_at
        varchar status
        numeric total_price
        timestamptz expires_at
        varchar idempotency_key "unique per player"
    }
    outbox_events {
        uuid id PK
        varchar routing_key
        jsonb payload
        timestamptz published_at
    }
```

The schema is changed only by [Flyway migrations](booking-app/src/main/resources/db/migration).

## API

Base path `/api/v1`. Errors use `application/problem+json` with a stable `code` property.

| Method and path | Access |
|---|---|
| `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | public |
| `GET /pitches`, `/pitches/{id}`, `/pitches/{id}/availability?date=` | public |
| `POST /pitches`, `PUT /pitches/{id}`, `PUT /pitches/{id}/opening-hours` | owner |
| `GET /pitches/my`, `/pitches/{id}/bookings` | owner |
| `POST /bookings`, `GET /bookings/my` | player |
| `GET /bookings/{id}`, `POST /bookings/{id}/cancel` | player who booked or pitch owner |
| `POST /bookings/{id}/confirm` | pitch owner |
| `GET /users/me`, `PUT` / `DELETE /users/me/telegram` | authenticated |
| `GET /admin/pitches`, `POST /admin/pitches/{id}/approve`, `/reject` | administrator |
| `GET /admin/users`, `POST /admin/users/{id}/block`, `/unblock` | administrator |

```bash
curl -X POST localhost:8080/api/v1/bookings \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Idempotency-Key: 5f0c2f0e-booking-1" \
  -H "Content-Type: application/json" \
  -d '{"pitchId": 1, "startAt": "2030-06-02T12:00:00Z", "endAt": "2030-06-02T13:30:00Z"}'
```

```json
{
  "status": 409,
  "title": "Conflict",
  "detail": "The pitch is already booked for the requested time.",
  "code": "SLOT_UNAVAILABLE"
}
```

The complete business rules and the assumptions behind them are in [docs/business-rules.md](docs/business-rules.md).

## Authentication flow

1. `POST /auth/login` returns an access token (HS256 JWT, 15 minutes) and a refresh token (256 random bits, 30 days).
2. The access token goes into the `Authorization: Bearer` header. The user id and role are read only from it.
3. `POST /auth/refresh` revokes the presented refresh token and returns a new pair.
4. Presenting an already used refresh token revokes the whole family of tokens that started at that login.
5. `POST /auth/logout` revokes the family.

The database contains only SHA-256 hashes of refresh tokens and BCrypt hashes of passwords.
Public registration accepts `PLAYER` and `OWNER`; the first administrator is created from environment variables.

## Architecture decisions

### Double-booking prevention

```sql
CONSTRAINT ex_bookings_no_overlap EXCLUDE USING gist (
    pitch_id WITH =,
    tstzrange(start_at, end_at, '[)') WITH &&
) WHERE (status IN ('PENDING', 'CONFIRMED'))
```

Creating a booking is one transaction:

1. Lock the pitch row.
2. Expire overlapping `PENDING` bookings whose deadline has passed. The constraint cannot depend on the current
   time and would still count them.
3. Check availability to give a clear answer in the common case.
4. Insert. If the check was wrong for any reason, the constraint rejects the row with SQLState `23P01`, which
   becomes `409 Conflict`.

The row lock is an optimization, not the guarantee. With the constraint alone, transactions inserting overlapping
rows wait for each other in cycles, and PostgreSQL breaks such a deadlock only after `deadlock_timeout` (1 s).
In the 50-thread test this took more than 45 seconds; with the lock it takes about 0.1 seconds.
A deadlock (`40P01`) is still handled: the transaction is retried, at most three attempts in total.

### Status changes

Confirmation, cancellation and expiration take a row lock (`SELECT ... FOR UPDATE`) and check the transition after
acquiring it, so exactly one of two competing transitions wins. The expiration job uses `SKIP LOCKED`.

### Idempotency

The key is stored in the booking row under a unique constraint `(player_id, idempotency_key)`. A repeated request is
compared with the stored pitch and time: equal requests get the original booking with `200`, different ones get `409`.
If parallel requests with one key collide, the losing transaction rolls back and the winner's booking is returned.

### Transactional outbox

A booking change and its event are committed together. A publisher sends events to RabbitMQ and marks them only
after a publisher confirm, so delivery is at least once. The consumer skips known event ids. Temporary Telegram
failures are retried with growing delays, then the message goes to the `notifications.dead` queue.

### Search cache

Only catalogue searches without free text are cached, for 60 seconds, and any pitch change evicts them after the
commit. Availability is always read from PostgreSQL.

## Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `DB_PASSWORD` | required | PostgreSQL password |
| `JWT_SECRET` | required | HS256 key, at least 32 characters |
| `RABBITMQ_PASSWORD` | required | RabbitMQ password |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | empty | First administrator |
| `TELEGRAM_BOT_TOKEN` | empty | Without it notifications are only logged |
| `CACHE_TYPE` | `redis` | `none` disables the search cache |
| `API_DOCS_ENABLED` | `true`, `false` in production | Swagger UI and OpenAPI document |

Hosts, ports and user names are listed in [.env.example](.env.example).

## Testing

```bash
./mvnw verify
```

Needs JDK 21 or newer and a running Docker daemon. Integration tests use real PostgreSQL, Redis and RabbitMQ
containers. Time is controlled by a test clock and threads by barriers, never by `Thread.sleep`.

Scenarios worth reading:

- [BookingConcurrencyIT](booking-app/src/test/java/kg/pitchbooking/booking/BookingConcurrencyIT.java): 50 parallel
  requests for one slot, parallel idempotent requests, confirmation against expiration
- [BookingConstraintIT](booking-app/src/test/java/kg/pitchbooking/booking/BookingConstraintIT.java): the PostgreSQL
  constraint without any application checks
- [AccessControlIT](booking-app/src/test/java/kg/pitchbooking/AccessControlIT.java): roles and ownership
- [NotificationDeliveryIT](notification-service/src/test/java/kg/pitchbooking/notification/NotificationDeliveryIT.java):
  retries, deduplication and the dead-letter queue

## Performance

Pitch search, 50 virtual users, 2000 pitches, 45 distinct queries, everything on one laptop
(Apple Silicon, 8 cores, Docker Desktop). Two alternating runs of 20 measured seconds each after a warm-up.

| Cache | Requests/s | Median | p95 | p99 |
|---|---|---|---|---|
| none, run 1 | 5369 | 7.8 ms | 21.1 ms | 30.0 ms |
| none, run 2 | 4442 | 9.2 ms | 26.2 ms | 39.3 ms |
| Redis, run 1 | 9171 | 5.0 ms | 9.5 ms | 12.8 ms |
| Redis, run 2 | 7964 | 5.5 ms | 11.6 ms | 18.1 ms |

The load generator shares the CPU with the application, so the numbers are useful only for comparison.
Method, query plans and conclusions: [docs/performance.md](docs/performance.md).

## Deployment

```bash
docker compose -f compose.yaml -f compose.prod.yaml up --build -d
```

Only Nginx publishes ports in this setup. It terminates TLS, redirects HTTP to HTTPS, limits the rate of
authentication requests and hides `/actuator`. Put `fullchain.pem` and `privkey.pem` into `deploy/nginx/certs`
first. For a local trial `./scripts/create-dev-certificate.sh` creates a self-signed pair.
Application containers run as an unprivileged user.

GitHub Actions runs `./mvnw verify` and builds both images for every pull request.

## Known limitations

- A blocked user keeps access until the current access token expires, at most 15 minutes.
- A user enters a Telegram chat id manually, and its ownership is not verified.
- Delivery to the real Telegram API has not been tested; automated tests use a local HTTP stub.
- A crash between sending a Telegram message and committing can produce a duplicate message.
- A cached search page may stay outdated for up to 60 seconds if Redis is unavailable during a pitch change or if
  a search runs at the same moment as the change. Booking prices are always read from PostgreSQL.
- Search does not filter by free time; availability is requested per pitch.
- Pitches cannot be deleted, and rejecting a pitch does not cancel its existing bookings.
- The number of pending bookings per player is not limited.
- There are no online payments, password recovery or e-mail verification.
- Database backups and metrics collection are not configured.
