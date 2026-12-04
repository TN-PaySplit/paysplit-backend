# PaySplit Backend (`TN-PaySplit/paysplit-backend`)

Production-grade Java 21 / Spring Boot 4.2.0 REST API powering **PaySplit** — an automated personal-finance salary-splitter backed by a double-entry ledger, priority split engine, Paystack virtual accounts & transfers, Dojah Nigeria KYC + liveness, and Resend transactional emails.

- **Frontend Repository:** [`TN-PaySplit/paysplit-frontend`](https://github.com/TN-PaySplit/paysplit-frontend)
- **Architecture & Decisions:** [`docs/architecture.md`](docs/architecture.md), [`docs/adr/`](docs/adr/), and [`docs/TOOL_CHOICES.md`](docs/TOOL_CHOICES.md)

## Tech Stack
- **Language & Framework:** Java 21 LTS, Spring Boot 4.2.0 (Spring Framework 7, Jackson 3, Virtual Threads), Maven Wrapper (`./mvnw`)
- **Database & Migrations:** PostgreSQL 16 (Supabase Supavisor IPv4 Session Pooler `:5432`), Spring Data JPA, Flyway (`ddl-auto: validate`)
- **Security & API:** Spring Security 7 (stateless JWT + BCrypt), RFC 9457 `ProblemDetail`, `springdoc-openapi` 3.2.1
- **Reliability & Tooling:** Caffeine, Bucket4j, ShedLock (JDBC), OpenPDF, Testcontainers, WireMock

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

## Running Tests
- **Unit & WebMvc slice tests** (no Docker required):
  ```bash
  ./mvnw test
  ```
- **Full verification including Testcontainers PostgreSQL integration tests (`*IT.java`):**
  ```bash
  ./mvnw verify -Pintegration
  ```

## Deployment (Koyeb Free Tier + Supabase)
- Build and run via the included multi-stage [`Dockerfile`](Dockerfile) tuned for 512 MB RAM (`-Xms128m -Xmx256m -XX:MaxMetaspaceSize=128m -XX:+UseSerialGC`).
- Set `SPRING_PROFILES_ACTIVE=prod` and point `DATABASE_URL` to Supabase's **Session Pooler (`:5432`)**, never Transaction Pooler (`:6543`).
