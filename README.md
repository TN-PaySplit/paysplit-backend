# PaySplit Backend (`TN-PaySplit/paysplit-backend`)

Production-grade Java 21 / Spring Boot 4.2.0 REST API powering **PaySplit** — an automated personal-finance salary-splitter backed by a double-entry ledger, priority split engine, Paystack virtual accounts & transfers, Dojah Nigeria KYC + liveness, OpenPDF receipts & statements, in-app notifications, Brevo transactional emails (with Resend fallback), and an isolated Admin operations console.

- **Live API (Koyeb):** https://tragic-therine-fashionblog-901f9d3d.cloud.mistral.run
- **Live Swagger UI:** https://tragic-therine-fashionblog-901f9d3d.cloud.mistral.run/swagger-ui.html
- **Frontend Repository:** [`TN-PaySplit/paysplit-frontend`](https://github.com/TN-PaySplit/paysplit-frontend)
- **Architecture & Decisions:** [`docs/architecture.md`](docs/architecture.md), [`docs/adr/`](docs/adr/), and [`docs/TOOL_CHOICES.md`](docs/TOOL_CHOICES.md)

## Tech Stack
- **Language & Framework:** Java 21 LTS, Spring Boot 4.2.0 (Spring Framework 7, Jackson 3 `tools.jackson.*`, Virtual Threads), Maven Wrapper (`./mvnw`)
- **Database & Migrations:** PostgreSQL 16 (Supabase Supavisor IPv4 Session Pooler `:5432`), Spring Data JPA, Flyway (`V1`–`V7`, `ddl-auto: validate`)
- **Security & API:** Spring Security 7 (stateless JWT + BCrypt-12 + RBAC `ROLE_CUSTOMER` / `ROLE_ADMIN`), RFC 9457 `ProblemDetail`, `springdoc-openapi` 3.2.1
- **Reliability & Tooling:** Caffeine, Bucket4j, ShedLock (JDBC), OpenPDF (`3.0.7`), Checkstyle, Testcontainers, WireMock

## Prerequisites
- **Java 21** (e.g. OpenJDK 21 / Eclipse Temurin 21)
- **Docker** (for local `postgres:16-alpine` and Testcontainers integration tests)

## Local Setup & Running

1. **Configure environment variables:**
   ```bash
   cp .env.example .env
   ```
2. **Start local PostgreSQL 16 (port `5435`):**
   ```bash
   docker compose up -d
   ```
3. **Run the API (Java 21):**
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```
   - Health endpoint: `http://localhost:8080/api/v1/system/health`
   - Actuator health: `http://localhost:8080/actuator/health`
   - OpenAPI JSON: `http://localhost:8080/v3/api-docs`
   - Swagger UI: `http://localhost:8080/swagger-ui.html`

## Running Tests & Quality Gates
- **Full verification (unit/WebMvc tests, JAR package, Checkstyle 0-violation gate):**
  ```bash
  ./mvnw verify
  ```
- **Testcontainers PostgreSQL integration tests (`*IT.java`):**
  ```bash
  ./mvnw verify -Pintegration
  ```

## Deployment (Koyeb Free Tier + Supabase)
- Build and run via the included multi-stage [`Dockerfile`](Dockerfile) using Spring Boot extracted-JAR layout (`jarmode=tools`) tuned for 512 MB RAM (`-Xms32m -Xmx128m -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -Xss256k -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:+ExitOnOutOfMemoryError`).
- Configure Koyeb HTTP health check on `/actuator/health/liveness` (`port 8080`, `grace_period 90s`).
- Set `SPRING_PROFILES_ACTIVE=prod` and point `DATABASE_URL` to Supabase's **Session Pooler (`:5432`)**, never Transaction Pooler (`:6543`).
