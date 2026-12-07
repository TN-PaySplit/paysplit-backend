# PaySplit — Tool, Sandbox, Platform & Architecture Choices (`paysplit-backend`)

This required deliverable records and justifies every **language**, **framework**, **external sandbox**, **hosting/database platform**, and **developer tool** used across **PaySplit** ([`TN-PaySplit/paysplit-backend`](https://github.com/TN-PaySplit/paysplit-backend) and [`TN-PaySplit/paysplit-frontend`](https://github.com/TN-PaySplit/paysplit-frontend)).

---

## 1. Languages

### Java 21 LTS — Backend Core, Double-Entry Ledger & Split Engine
- **Why chosen:** Long-term support JVM featuring **Virtual Threads** (`spring.threads.virtual.enabled=true`) so concurrent external HTTP calls (Paystack transfers, Dojah KYC lookups, Brevo email dispatch) scale cleanly using straightforward imperative code without reactive WebFlux complexity.
- **Financial safety:** Native 64-bit `long` primitives model integer minor units (`kobo`) and basis points (`bps`) deterministically with zero floating-point rounding drift.

### SQL (PostgreSQL 16) — Relational Ledger & Locking
- **Why chosen:** Salary splitting and double-entry accounting require true relational ACID transactions, pessimistic row locking (`SELECT ... FOR UPDATE`), unique idempotency constraints, and database-enforced ledger invariants (`CHECK (amount_minor > 0)`).

### TypeScript 5.8 (`strict: true`, `noUncheckedIndexedAccess: true`) — Frontend & BFF
- **Why chosen:** Eliminates runtime `undefined` errors and enforces compile-time contract sync against OpenAPI-generated types (`openapi-typescript`) with zero `any` casts.

---

## 2. Frameworks & Core Libraries

### Spring Boot 4.2.0 + Spring Security 7 (Modular Monolith + Hexagonal Ports)
- **Why chosen over Spring Boot 3.5.x or Microservices:** Spring Boot 4.2.0 provides modularized starters, Spring Framework 7, native Jackson 3 (`tools.jackson.*`), stateless JWT resource-server security with RBAC (`ROLE_CUSTOMER` / `ROLE_ADMIN`), and native RFC 9457 `ProblemDetail` error responses. Structuring the backend as a **Modular Monolith** ([ADR-0001](adr/0001-modular-monolith-and-hexagonal-ports.md)) keeps salary deposits, rule locking, double-entry postings, and idempotency records inside a single PostgreSQL ACID transaction while avoiding microservice network and RAM overhead on a 512 MB free-tier host.

### Spring Data JPA + Flyway (`V1`–`V7`, `ddl-auto: validate`)
- **Why chosen:** Versioned SQL migrations guarantee identical schemas across local Docker, Testcontainers CI, and Supabase production while `ddl-auto: validate` prevents accidental schema drift.

### ShedLock (JDBC) + Caffeine + Bucket4j (Zero-Redis Operational Stack)
- **Why chosen over Redis:** Free-tier architectures benefit from minimizing moving parts and memory pressure.
  - **ShedLock (JDBC):** Uses PostgreSQL row locks to prevent duplicate scheduled executions (payday reminders, transfer reconciliation, stale split recovery) across restarts or overlapping ticks.
  - **Caffeine:** Bounded in-memory cache for Paystack bank lists and NUBAN lookups.
  - **Bucket4j:** Low-overhead token-bucket API rate limiting protecting auth, OTP, KYC, and financial mutation endpoints.

### OpenPDF (`3.0.7`) + Streaming RFC-4180 CSV
- **Why chosen over Puppeteer / Headless Chromium:** Generating transaction receipts and account statements natively in Java via OpenPDF consumes only megabytes of heap (fitting safely inside Koyeb's 512 MB container), while our streaming CSV exporter neutralizes spreadsheet formula-injection prefixes (`=`, `+`, `-`, `@`).

### Next.js 16 (App Router) + React 19 + Tailwind CSS v4 + TanStack Query v5 + Zod v4 (Frontend)
- **Why chosen:** Provides server-rendered shells, an isolated `src/proxy.ts` portal guard, and a same-origin `/api/proxy/*` BFF Route Handler layer that stores JWTs in `HttpOnly; Secure; SameSite=Lax` cookies (`ps_session` for customers, `ps_admin_session` for admins) — avoiding both `localStorage` XSS exposure and cross-site third-party cookie blocks between Vercel and Koyeb.

---

## 3. External Sandboxes & Integrations (Behind Hexagonal Ports)

Every vendor sits behind a clean domain interface (`PaymentProvider`, `VerificationProvider`, `EmailProvider`) under `com.paysplit.integration.*` so domain logic remains 100% vendor-agnostic and testable via WireMock:

- **Paystack (Test Mode Sandbox):** Chosen for Nigerian payment rails — Dedicated Virtual Account (DVA) provisioning, Nigerian bank directory & 10-digit NUBAN account-name resolution, HMAC-SHA512 verified webhook ingestion (`webhook_events`), and idempotent outward bank transfers (`SPLIT_PAYOUT_HOLD` -> `SETTLED`/`REVERSED`), plus an isolated Admin Test Pay-In simulator (`admin_test_payins`) for deterministic end-to-end testing.
- **Dojah (Sandbox) + International Port:** Chosen for Nigerian BVN and NIN verification plus selfie/liveness checks routed through `RegionRouter`, storing only masked identifiers (`MaskingUtils`) and salted SHA-256 hashes, alongside an International Passport/Driver's License upload flow backed by Admin manual compliance review.
- **Brevo (Free Tier HTTPS REST API) + Resend Fallback:** Cloud PaaS providers block outbound SMTP ports, and Resend's free unverified-domain tier only allows sending to the account owner's email address. Brevo's `/v3/smtp/email` HTTPS API (300 emails/day free) allows a verified individual sender email to deliver real branded OTP, password-reset, payday-reminder, and split-summary emails to **any reviewer's inbox** without buying a custom DNS domain, while keeping Resend wired behind `RoutingEmailProvider`.

---

## 4. Hosting & Database Platforms (Free Tier)

- **Koyeb Free Tier (`https://paysplit-api.cloud.mistral.run`):** Hosts the Dockerized Spring Boot 4.2.0 API with custom TLS and `/actuator/health/liveness` probes. Tuned via Spring Boot extracted JAR layers (`jarmode=tools`), bounded Hibernate query plan cache (`64`), HikariCP (`maximum-pool-size: 4`), and tight JVM flags (`-Xms32m -Xmx128m -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -Xss256k -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:+ExitOnOutOfMemoryError`) to stay well below 512 MB RAM ([ADR-0003](adr/0003-supabase-session-pooler-and-koyeb-512mb.md)).
- **Supabase Free Tier (PostgreSQL 16 via Supavisor IPv4 Session Pooler `:5432`):** Chosen for managed PostgreSQL 16 persistence. Port `5432` (Session Mode) is used strictly instead of direct DB endpoints (IPv6-only) or Port `6543` (Transaction Mode, which breaks Flyway advisory locks and Hibernate prepared statements).
- **Vercel Free Tier (`https://my-paysplit.vercel.app`):** Hosts the Next.js 16 web application and BFF proxy (`maxDuration = 60`), including automatic 45s cold-start retry/normalization when waking the Koyeb free-tier backend.

---

## 5. Developer, Contract & Testing Tools

- **`springdoc-openapi` 3.2.1 + `openapi-typescript`:** Generates OpenAPI 3.1 specs (`/v3/api-docs` & `/swagger-ui.html`) consumed directly by the frontend to prevent DTO drift.
- **JUnit 5 + Testcontainers (PostgreSQL 16) + WireMock (`3.13.2`):** Verifies double-entry ledger math, `SELECT ... FOR UPDATE` concurrency, Flyway migrations, and sandbox HTTP/webhook adapters against real database and mock HTTP servers.
- **Checkstyle (`14.5.0`) + Maven Wrapper (`./mvnw`) + Vitest + Playwright + `@axe-core/playwright`:** Enforces zero-violation Java style checks during `./mvnw verify` alongside frontend unit, E2E, and WCAG 2.2 AA accessibility suites.
