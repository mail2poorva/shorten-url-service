# URL Shortener — Spring Boot REST API

A production-minded URL shortener that accepts a long URL, generates a short code, and redirects
users to the original URL. It supports **custom aliases**, is **safe under concurrent creation**
(collisions and races handled correctly), uses a **cache** to speed up hot links, and exposes
**metadata** (creation time, access count, expiry).

- Java 21 · Spring Boot 3.3
- Spring Web · Spring Data JPA · Bean Validation · Spring Cache (Caffeine)
- H2 in-memory database (zero external setup)
- Redirect uses **HTTP 307 Temporary Redirect**

---

## 1. Request lifecycle & data flow

### 1.1 High-level components

```mermaid
flowchart LR
    Client -->|HTTP| Controller
    subgraph App[Spring Boot Service]
        Controller --> Service
        Service --> Cache[(Caffeine cache)]
        Service --> Repo[Spring Data JPA]
    end
    Repo --> DB[(H2 in-memory)]
    Cache -. optional swap .-> Redis[(Redis - distributed)]
```

Layering: `Controller` (HTTP/DTO/validation) → `Service` (business rules, caching, transactions)
→ `Repository` (persistence) → `Database` (unique constraint = source of truth for uniqueness).

### 1.2 Create a short URL — `POST /api/v1/urls`

```mermaid
sequenceDiagram
    participant C as Client
    participant API as UrlController
    participant SVC as UrlService
    participant DB as H2
    participant CACHE as Caffeine

    C->>API: POST /api/v1/urls {longUrl, customAlias?, expiresAt?}
    API->>API: Validate payload (URL format, alias charset)
    alt custom alias provided
        API->>SVC: create(longUrl, alias)
        SVC->>DB: INSERT (short_code = alias)  [UNIQUE]
        alt unique violation
            DB-->>SVC: DataIntegrityViolationException
            SVC-->>API: AliasAlreadyExistsException
            API-->>C: 409 Conflict
        else success
            DB-->>SVC: row saved
        end
    else auto-generate
        SVC->>DB: INSERT placeholder -> obtain sequence id
        SVC->>SVC: code = base62(id)
        SVC->>DB: UPDATE short_code = code
    end
    SVC->>CACHE: put(shortCode -> {longUrl, expiresAt})
    SVC-->>API: UrlMapping
    API-->>C: 201 Created {shortUrl, metadata}
```

### 1.3 Redirect — `GET /{shortCode}` (hot path)

```mermaid
sequenceDiagram
    participant C as Client
    participant API as RedirectController
    participant CACHE as Caffeine
    participant SVC as UrlService
    participant DB as H2

    C->>API: GET /{shortCode}
    API->>CACHE: get(shortCode)
    alt cache hit
        CACHE-->>API: {longUrl, expiresAt}
    else cache miss
        API->>SVC: resolve(shortCode)
        SVC->>DB: SELECT WHERE short_code = ?
        alt not found
            SVC-->>API: 404 Not Found
        else found
            DB-->>SVC: mapping
            SVC->>CACHE: put(shortCode -> ...)
        end
    end
    alt expired
        API->>CACHE: evict(shortCode)
        API-->>C: 410 Gone
    else valid
        API->>DB: UPDATE access_count = access_count + 1 (atomic)
        API-->>C: 307 Temporary Redirect -> longUrl
    end
```

### 1.4 Data model

```mermaid
erDiagram
    URL_MAPPING {
        BIGINT   id PK "sequence-backed"
        VARCHAR  short_code UK "unique index"
        VARCHAR  long_url
        BIGINT   access_count "atomic increment"
        TIMESTAMP created_at
        TIMESTAMP expires_at "nullable"
    }
```

---

## 2. How concurrency & correctness are handled

This is the core of the design:

1. **Custom-alias race (two users, same alias).**
   We deliberately avoid *check-then-insert* (a TOCTOU race). Both requests `INSERT`, and the
   `UNIQUE` index on `short_code` lets the database serialize them: exactly one commits, the other
   raises `DataIntegrityViolationException`, which we translate to **`409 Conflict`**. Correct under
   any level of concurrency, with no application-level locks.
   *Verified by `ConcurrentAliasIntegrationTest` — 32 simultaneous requests → exactly 1 success, 31 conflicts.*

2. **Auto-generated codes never collide.**
   The code is `base62(id)` where `id` comes from a monotonic DB sequence. Concurrent requests get
   distinct ids → distinct codes → **no collisions and no retry loops**.

3. **Access counter is lost-update safe.**
   Incremented via an atomic SQL `UPDATE ... SET access_count = access_count + 1` (see
   `UrlMappingRepository.incrementAccessCount`) rather than read-modify-write in Java, so parallel
   redirects never lose counts.

4. **Caching for hot links.**
   `UrlService.resolve` is `@Cacheable` (Caffeine). Cache is populated on create and on first
   redirect; expiry is enforced on read and the entry is evicted when a link is found expired.
   The cache is a clean seam — swap Caffeine for Redis by changing `spring.cache.type` and adding
   the Redis starter, with no service-code changes.

---

## 3. API reference

Base URL (default): `http://localhost:8080`

### Create a short URL
`POST /api/v1/urls`

Request body:
```json
{
  "longUrl": "https://www.example.com/some/very/long/path?q=1",
  "customAlias": "my-link",          // optional, 3-30 chars of [A-Za-z0-9_-]
  "expiresAt": "2030-01-01T00:00:00Z" // optional, ISO-8601 instant
}
```

`201 Created`:
```json
{
  "shortCode": "my-link",
  "shortUrl": "http://localhost:8080/my-link",
  "longUrl": "https://www.example.com/some/very/long/path?q=1",
  "accessCount": 0,
  "createdAt": "2026-01-01T12:00:00Z",
  "expiresAt": null
}
```

### Redirect
`GET /{shortCode}` → `307 Temporary Redirect` with `Location: <longUrl>`

### Metadata
`GET /api/v1/urls/{shortCode}` → `200 OK` with the same JSON shape as create (includes live `accessCount`).

### Status codes

| Scenario | Status |
|---|---|
| Created | `201 Created` |
| Redirect | `307 Temporary Redirect` |
| Custom alias already taken | `409 Conflict` |
| Unknown short code | `404 Not Found` |
| Expired link | `410 Gone` |
| Invalid request (bad URL / alias) | `400 Bad Request` (RFC 7807 `ProblemDetail`) |

---

## 4. Setup, run & test

### Prerequisites
- **JDK 21** (only hard requirement)
- No Maven install needed — use the bundled **Maven Wrapper** (`./mvnw`). On first run it downloads
  Maven automatically. (`mvnw.cmd` on Windows.)

### Build
```bash
./mvnw clean verify
```

### Run
```bash
./mvnw spring-boot:run
# or run the packaged jar:
./mvnw clean package
java -jar target/url-shortener-0.1.0.jar
```
App starts on `http://localhost:8080`. Health check: `http://localhost:8080/actuator/health`.
(The H2 web console is intentionally disabled so it is never exposed on a public deployment.)

### Try it with curl
```bash
# create (auto-generated code)
curl -s -X POST localhost:8080/api/v1/urls \
  -H 'Content-Type: application/json' \
  -d '{"longUrl":"https://spring.io/projects/spring-boot"}'

# create with a custom alias
curl -s -X POST localhost:8080/api/v1/urls \
  -H 'Content-Type: application/json' \
  -d '{"longUrl":"https://spring.io","customAlias":"spring"}'

# follow the redirect (-L) or inspect headers (-i)
curl -i localhost:8080/spring

# metadata
curl -s localhost:8080/api/v1/urls/spring
```

### Test
```bash
./mvnw test          # unit + integration tests
```

Test suite (17 tests):

| Test | What it proves |
|---|---|
| `Base62EncoderTest` | Encoding/decoding round-trips, edge cases, uniqueness |
| `UrlServiceTest` | Core service logic: generated codes, alias use, duplicate → conflict, cache population, atomic counter, not-found |
| `RedirectIntegrationTest` | End-to-end HTTP: create → **307 + Location**, access-count increments, 404, duplicate alias → 409 |
| `ConcurrentAliasIntegrationTest` | 32 concurrent requests for the same alias → exactly one 201, rest 409 |

---

## 5. Configuration

Key settings in `src/main/resources/application.yml`:

| Property | Default | Purpose |
|---|---|---|
| `app.base-url` | `http://localhost:8080` | Prefix used to build the returned `shortUrl` |
| `server.port` | `8080` | HTTP port |
| `spring.cache.caffeine.spec` | `maximumSize=10000,expireAfterWrite=10m` | Cache size / TTL |
| `spring.threads.virtual.enabled` | `true` | Virtual threads for cheap concurrency (Java 21) |

---

## 6. CI

GitHub Actions (`.github/workflows/ci.yml`) runs on every push / PR to `main`:
sets up JDK 21, then `./mvnw -B verify` (compile + unit + integration tests), and uploads the
Surefire test reports as a build artifact.

---

## 7. Deployment (DigitalOcean)

The service is container-ready (`Dockerfile`) and env-driven:

| Env var | Purpose | Example |
|---|---|---|
| `PORT` | Port the app listens on (injected by the platform) | `8080` |
| `APP_BASE_URL` | Prefix used to build returned short URLs | `https://your-app.ondigitalocean.app` |

Health check endpoint for probes/load balancers: `GET /actuator/health`.

### Option 1 — App Platform (recommended, deploys from GitHub)

App Platform builds the `Dockerfile`, gives you HTTPS + a domain, and redeploys on every push to
`main`. A ready-to-use spec lives at [`.do/app.yaml`](.do/app.yaml).

**Via the dashboard:**
1. Go to <https://cloud.digitalocean.com/apps> → **Create App** → **GitHub** and pick
   `mail2poorva/shorten-url-service` (branch `main`). Authorize DigitalOcean to access the repo.
2. It auto-detects the `Dockerfile`. Set **HTTP port** to `8080` and **health check path** to
   `/actuator/health`.
3. Add env var `APP_BASE_URL` = `${APP_URL}` (App Platform resolves this to the live URL).
4. Pick the **Basic** plan, create, and wait for the build. Your service is live at the shown URL.

**Via `doctl` (CLI) using the committed spec:**
```bash
# install + authenticate the DigitalOcean CLI once
doctl auth init

# create the app from the spec
doctl apps create --spec .do/app.yaml

# later, to push spec changes:
doctl apps list                       # find the app id
doctl apps update <APP_ID> --spec .do/app.yaml
```

### Option 2 — Droplet with Docker

```bash
# on your machine: build and push to a registry (Docker Hub / DO Container Registry)
docker build -t <registry>/shorten-url-service:latest .
docker push <registry>/shorten-url-service:latest

# on the Droplet (Ubuntu with Docker installed):
docker run -d --name url-shortener -p 80:8080 \
  -e APP_BASE_URL="http://<droplet-ip>" \
  <registry>/shorten-url-service:latest
```

### Option 3 — Droplet with the jar (no Docker)
```bash
# on the Droplet: install JDK 21, copy the built jar, then:
APP_BASE_URL="http://<droplet-ip>" java -jar url-shortener-0.1.0.jar
# (wrap in a systemd unit for auto-restart in real use)
```

> **Important — persistence caveat.** The app uses an **in-memory H2** database, so **data is lost
> on every restart/redeploy** and is **not shared across multiple instances**. That's fine for a
> demo or single-instance deploy. For durable, horizontally-scalable production, switch to
> **DigitalOcean Managed PostgreSQL** (add the `postgresql` driver + datasource env vars) and
> optionally **Managed Redis** for a shared cache — both are isolated changes thanks to the layering.

---

## 8. Project layout

```
src/main/java/com/example/urlshortener
├── UrlShortenerApplication.java      # entry point (@EnableCaching)
├── controller/
│   ├── UrlController.java            # POST create, GET metadata
│   └── RedirectController.java       # GET /{shortCode} -> 307
├── service/
│   ├── UrlService.java               # business logic + caching + transactions
│   ├── Base62Encoder.java            # id -> short code
│   └── CachedTarget.java             # cached value (longUrl, expiresAt)
├── repository/UrlMappingRepository.java  # incl. atomic increment query
├── entity/UrlMapping.java            # unique index on short_code
├── dto/                              # CreateUrlRequest, UrlResponse
└── exception/                        # typed exceptions + GlobalExceptionHandler
```

---

## 9. Notes on "production-ready" and next steps

Implemented: concurrency-safe creation, collision-free generation, alias conflict handling,
caching, atomic metrics, validation, RFC 7807 errors, expiry, tests, CI.

Natural extensions when moving to real scale (each is an isolated change thanks to the layering):
- Swap H2 → PostgreSQL and Caffeine → Redis (distributed cache across instances).
- Make `recordAccess` asynchronous / batched for extreme redirect throughput.
- Add rate limiting and authentication on the create endpoint.
- Add Flyway migrations instead of `ddl-auto`.
- Add observability (Micrometer/Actuator metrics, tracing).
