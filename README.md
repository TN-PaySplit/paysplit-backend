# PaySplit Backend (`TN-PaySplit/paysplit-backend`)

Production-grade **Java 21 / Spring Boot 4.2.0** REST API powering **PaySplit** — a personal-finance fintech platform that automatically splits incoming salary deposits across internal savings wallets and external bank beneficiaries according to user-defined priority rules, backed by an immutable double-entry ledger.

This repository owns the core accounting ledger, priority split engine, Paystack virtual accounts & bank transfers, Dojah Nigeria KYC + liveness verification, OpenPDF receipts & statements, Brevo transactional emails (with Resend fallback), ShedLock background reconciliation, and RBAC-isolated Admin operations endpoints. It integrates directly with [`TN-PaySplit/paysplit-frontend`](https://github.com/TN-PaySplit/paysplit-frontend).

---

## Submission Deliverables & Live Links

| Deliverable Criterion | Resource / Link |
| :--- | :--- |
| **Live Web App (Free Host — Vercel)** | [https://my-paysplit.vercel.app](https://my-paysplit.vercel.app) |
| **Live Admin Console (Free Host — Vercel)** | [https://my-paysplit.vercel.app/admin/login](https://my-paysplit.vercel.app/admin/login) |
| **Live Backend API (Free Host — Koyeb)** | [https://paysplit-api.cloud.mistral.run](https://paysplit-api.cloud.mistral.run) ([Health Check](https://paysplit-api.cloud.mistral.run/api/v1/system/health)) |
| **Live OpenAPI 3.1 / Swagger UI** | [https://paysplit-api.cloud.mistral.run/swagger-ui.html](https://paysplit-api.cloud.mistral.run/swagger-ui.html) |
| **Public Backend Repository** | [`https://github.com/TN-PaySplit/paysplit-backend`](https://github.com/TN-PaySplit/paysplit-backend) |
| **Public Frontend Repository** | [`https://github.com/TN-PaySplit/paysplit-frontend`](https://github.com/TN-PaySplit/paysplit-frontend) |
| **Overview of Approach** | [Overview of Approach & Architecture](#overview-of-approach--architecture) & [`docs/architecture.md`](docs/architecture.md) |
| **Setup & How to Run** | [Local Setup & How to Run](#local-setup--how-to-run) |
| **Tool-Choice Writeup (Required)** | [Tool-Choice Writeup](#tool-choice-writeup-languages-frameworks-sandboxes-platforms--tools) & [`docs/TOOL_CHOICES.md`](docs/TOOL_CHOICES.md) |
| **Architecture Decision Records (ADRs)** | [`docs/adr/`](docs/adr/) |

### Live Reviewer Demo Credentials (Sandbox)

- **Admin Console URL:** [https://my-paysplit.vercel.app/admin/login](https://my-paysplit.vercel.app/admin/login)
- **Admin Email:** `reviewer@paysplit.ng`
- **Admin Password:** `PaySplitReview2026!` *(dedicated shared reviewer account — please do not change this password)*
- **Customer Onboarding KYC (Dojah Sandbox):** Nigeria `BVN: 22222222222` or `NIN: 70123456789` (also available via one-click autofill buttons on `/onboarding/kyc`).

> **Note on Free-Tier Cold Starts:** This service runs inside a memory-tuned 512 MB Docker container on Koyeb's free tier, which sleeps after idle intervals. The initial request after inactivity takes **30–45 seconds** to wake the JVM; `/api/v1/system/health` and the Next.js BFF proxy handle wake-up gracefully.

---

## Overview of Approach & Architecture

PaySplit's backend is built as a **Modular Monolith with Hexagonal (Ports & Adapters) boundaries** ([ADR-0001](docs/adr/0001-modular-monolith-and-hexagonal-ports.md)). Every money movement commits atomically inside PostgreSQL 16 while all external vendors remain strictly isolated behind domain interfaces.

```text
┌───────────────────────┐  ┌───────────────────────┐
│  Next.js 16 BFF Proxy │  │    Signed Webhooks    │
│   Bearer JWT + Idem.  │  │ Paystack HMAC • Dojah │
└───────────┬───────────┘  └───────────┬───────────┘
            │                          │
            └────────────┬─────────────┘
                         ▼
┌──────────────────────────────────────────────────┐
│     Spring Boot 4.2 Modular Monolith (Koyeb)     │
│    Auth • KYC • Split Engine • Ledger • Admin    │
└───────────┬──────────────────────────┬───────────┘
            │                          │
  SELECT FOR UPDATE              Hexagonal Ports
 Double-Entry Ledger         Payment • KYC • Email
            │                          │
            ▼                          ▼
┌───────────────────────┐  ┌───────────────────────┐
│     PostgreSQL 16     │  │  External Sandboxes   │
│  Supabase Pool :5432  │  │ Paystack•Dojah•Brevo  │
└───────────────────────┘  └───────────────────────┘
```

### 1. Double-Entry Ledger & Integer Minor-Unit Precision ([ADR-0002](docs/adr/0002-double-entry-ledger-and-minor-units.md))
- **Zero Floating-Point Arithmetic:** All amounts are stored and calculated in 64-bit `long` minor units (`kobo`, where `₦1.00 = 100 kobo`). Percentage split rules are stored in integer basis points (`10,000 bps = 100.00%`) and computed via deterministic floor division (`Math.floorDiv`) against the original confirmed salary deposit amount so rounding can never exceed available funds.
- **Immutable Balanced Postings:** Balances are derived from append-only double-entry `ledger_entries` (`SUM(DEBIT) == SUM(CREDIT)`) across `SALARY_DEPOSIT`, `SPLIT_ALLOCATION`, `SPLIT_PAYOUT_HOLD`, `SPLIT_PAYOUT_SETTLED`, `SPLIT_PAYOUT_REVERSED`, and `WALLET_MOVE_TO_SALARY`.

### 2. Priority Split Engine & Multi-Phase External Payout Safety
When a salary deposit arrives (via HMAC-SHA512 verified Paystack webhook or Admin Test Pay-In) or a user triggers **Run Now**, active split rules execute in user-defined priority order (`1` highest -> `10` lowest), leaving any unallocated remainder safely in `USER_SALARY_AVAILABLE`:
1. **Phase A — Atomic Lock & Reservation:** Acquires pessimistic `SELECT ... FOR UPDATE` locks on `USER_SALARY_AVAILABLE` and the `salary_deposit` record, posts internal savings wallet credits immediately, moves external beneficiary allocations into `USER_PENDING_PAYOUT`, records idempotency state, and commits — releasing database connections rapidly.
2. **Phase B — Idempotent External Dispatch:** Calls Paystack's Transfer API outside the database transaction lock using deterministic transfer references.
3. **Phase C — Webhook Settlement & ShedLock Reconciliation:** Paystack transfer webhooks and ShedLock-guarded scheduled reconciliation jobs finalize `USER_PENDING_PAYOUT -> EXTERNAL_PAYOUT_CLEARING` on settlement or post compensating reversals back to `USER_SALARY_AVAILABLE` on failure.

### 3. Security, Privacy & Operational Isolation
- **Stateless JWT + Portal RBAC:** Spring Security 7 enforces `ROLE_CUSTOMER` on `/api/v1/**` customer resources and `ROLE_ADMIN` on `/api/v1/admin/**`, paired with BCrypt (cost 12) password hashing and refresh-token rotation with reuse-family revocation.
- **PII Protection & Auditability:** Raw BVN/NIN values are never persisted in plaintext — only masked display strings (`MaskingUtils`) and salted SHA-256 deduplication hashes are stored, alongside immutable `audit_logs` for administrative actions.
- **Standardized Error Contracts:** All domain, validation, auth, and rate-limit failures emit structured RFC 9457 `ProblemDetail` JSON responses.

### 4. Domain Modules (`com.paysplit.*`)
- **Core Domain:** `common`, `auth`, `kyc`, `account`, `destination`, `split`, `ledger`, `transfer`, `transaction`, `dashboard`, `notification`, `audit`, `admin`
- **Hexagonal Adapters (`com.paysplit.integration.*`):** `paystack`, `dojah`, `international`, `brevo`, `resend`

---

## Local Setup & How to Run

### Prerequisites
- **Java 21 LTS** (OpenJDK 21 / Eclipse Temurin 21)
- **Docker** (for local `postgres:16-alpine` via Docker Compose and Testcontainers integration tests)
- *(Maven installation is optional — `./mvnw` Maven Wrapper is included)*

### Environment Variables

The `local` Spring profile ([`src/main/resources/application-local.yml`](src/main/resources/application-local.yml)) works out of the box against the included `docker-compose.yml` PostgreSQL container (`localhost:5435`, user/password `paysplit`). To configure external sandbox keys (`Paystack`, `Dojah`, `Brevo`/`Resend`), copy `.env.example` and export your variables:

```bash
cp .env.example .env
```

| Variable Group | Variables | Purpose |
| :--- | :--- | :--- |
| **Core & Database** | `SPRING_PROFILES_ACTIVE`, `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `FRONTEND_URL`, `JWT_SECRET` | Profile (`local` or `prod`), PostgreSQL JDBC connection, CORS origin, and 256-bit JWT signing key |
| **Paystack Sandbox** | `PAYSTACK_BASE_URL`, `PAYSTACK_SECRET_KEY`, `PAYSTACK_WEBHOOK_SECRET` | Dedicated virtual accounts, NUBAN lookup, outward bank transfers, and HMAC-SHA512 webhook verification |
| **Dojah Sandbox** | `DOJAH_BASE_URL`, `DOJAH_APP_ID`, `DOJAH_SECRET_KEY`, `DOJAH_WEBHOOK_SECRET` | Nigerian BVN/NIN identity verification and selfie liveness check |
| **Email (`Brevo` / `Resend`)** | `BREVO_API_KEY`, `BREVO_SENDER_EMAIL`, `BREVO_SENDER_NAME` *(or `RESEND_API_KEY`, `RESEND_FROM_EMAIL`)* | Transactional OTP, password reset, payday reminder, and split summary emails over HTTPS |

### Step-by-Step Startup

1. **Clone the repository:**
   ```bash
   git clone https://github.com/TN-PaySplit/paysplit-backend.git
   cd paysplit-backend
   ```
2. **Start local PostgreSQL 16 (host port `5435`):**
   ```bash
   docker compose up -d
   ```
3. **(Optional) Load custom `.env` sandbox credentials into your shell:**
   ```bash
   cp .env.example .env
   set -a && source .env && set +a
   ```
4. **Run the Spring Boot API (`local` profile on `http://localhost:8080`):**
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```
   Flyway automatically applies migrations `V1`–`V7` on startup, and in `local` profile seeds a local development admin (`admin@paysplit.ng` / `AdminPaySplit123!`; disabled by default in `prod`).

5. **Verify local endpoints:**
   - System Health: `http://localhost:8080/api/v1/system/health`
   - Actuator Liveness: `http://localhost:8080/actuator/health/liveness`
   - OpenAPI 3.1 JSON: `http://localhost:8080/v3/api-docs`
   - Interactive Swagger UI: `http://localhost:8080/swagger-ui.html`

### Running Tests & Quality Gates

- **Unit & WebMvc tests, JAR build, and Checkstyle (0-violation gate):**
  ```bash
  ./mvnw verify
  ```
- **Testcontainers PostgreSQL 16 & WireMock integration suite (`*IT.java`):**
  ```bash
  ./mvnw verify -Pintegration
  ```

### Deployment (Koyeb Free Tier + Supabase PostgreSQL 16)
- Multi-stage [`Dockerfile`](Dockerfile) builds an extracted Spring Boot layout (`java -Djarmode=tools ... extract`) tuned specifically for Koyeb's 512 MB RAM ceiling (`-Xms32m -Xmx128m -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -Xss256k -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:+ExitOnOutOfMemoryError`).
- Koyeb HTTP health check targets `/actuator/health/liveness` (`port 8080`, `grace_period 90s`).
- `SPRING_PROFILES_ACTIVE=prod` connects to Supabase's **Supavisor IPv4 Session Pooler (`:5432`)**, never Transaction Pooler (`:6543`).

---

## Tool-Choice Writeup: Languages, Frameworks, Sandboxes, Platforms & Tools

> Detailed rationale and Architecture Decision Records are also maintained in [`docs/TOOL_CHOICES.md`](docs/TOOL_CHOICES.md) and [`docs/adr/`](docs/adr/).

### 1. Languages
| Choice | Why We Chose It |
| :--- | :--- |
| **Java 21 LTS** | Provides **Virtual Threads** (`spring.threads.virtual.enabled=true`) for high-concurrency external HTTP calls (Paystack, Dojah, Brevo) with readable imperative code, exact 64-bit `long` arithmetic for kobo and basis-point math, and strong compile-time type safety. |
| **SQL / PostgreSQL 16** | Enforces ACID transaction atomicity, pessimistic `SELECT ... FOR UPDATE` locks, unique idempotency keys, and `CHECK (amount_minor > 0)` double-entry ledger invariants directly in the database engine. |
| **TypeScript 5.8 (`strict: true`)** *(Frontend)* | Consumes `springdoc-openapi` schemas via `openapi-typescript` with `noUncheckedIndexedAccess: true` so API contract changes surface immediately at compile time. |

### 2. Frameworks & Core Libraries
| Choice | Why We Chose It |
| :--- | :--- |
| **Spring Boot 4.2.0 + Spring Security 7** | Modular starters, Spring Framework 7, native Jackson 3 (`tools.jackson.*`), stateless JWT + RBAC (`ROLE_CUSTOMER` / `ROLE_ADMIN`), and first-class RFC 9457 `ProblemDetail` responses. |
| **Spring Data JPA + Flyway (`V1`–`V7`, `ddl-auto: validate`)** | Guarantees repeatable version-controlled schema evolution across local Docker, Testcontainers, and Supabase production while prohibiting unsafe Hibernate auto-DDL. |
| **ShedLock (JDBC) + Caffeine + Bucket4j** | Eliminates the cost and operational overhead of an external Redis cluster: ShedLock coordinates scheduled jobs (payday reminders, transfer reconciliation, stale split recovery) via PostgreSQL, while Caffeine and Bucket4j handle bounded in-memory bank-list caching and per-endpoint rate limiting. |
| **OpenPDF `3.0.7` + Streaming RFC-4180 CSV** | Generates deterministic PDF receipts and account statements in pure Java with negligible heap footprint (whereas headless Chromium would exceed Koyeb's 512 MB RAM ceiling) and neutralizes CSV formula injection. |
| **Next.js 16 (App Router) + Tailwind CSS v4 + TanStack Query v5** *(Frontend)* | Delivers server-rendered shells, a same-origin `/api/proxy/*` BFF storing JWTs in `HttpOnly; Secure; SameSite=Lax` cookies, WCAG 2.2 AA accessible Radix/`shadcn/ui` components, and deterministic financial cache invalidation. |

### 3. External Sandboxes & Integrations
| Sandbox / Provider | Why We Chose It |
| :--- | :--- |
| **Paystack (Test Mode)** | Standard Nigerian payment infrastructure providing Dedicated Virtual Accounts (DVA), Nigerian bank directory & 10-digit NUBAN resolution, idempotent outward bank transfers, and HMAC-SHA512 signed webhooks behind `PaymentProvider`. |
| **Dojah (Sandbox)** | Dedicated African KYC sandbox supporting Nigerian BVN/NIN verification and selfie liveness checks behind `VerificationProvider` + `RegionRouter`, complemented by an International document path and Admin manual compliance review. |
| **Brevo (Free Tier HTTPS API) + Resend Fallback** | Free PaaS containers block raw SMTP ports, and Resend's free unverified-domain sandbox restricts recipient delivery to the account owner's email. Brevo's `/v3/smtp/email` HTTPS API (300 free emails/day) enables real branded OTP and split-notification delivery from a verified sender address to **any reviewer's inbox** without buying a custom domain, while keeping Resend supported behind `RoutingEmailProvider`. |

### 4. Hosting & Database Platforms (Free Tier)
| Platform | Why We Chose It |
| :--- | :--- |
| **Koyeb Free Tier** *(Backend Container)* | Hosts our Dockerized Java 21 API with custom TLS (`https://paysplit-api.cloud.mistral.run`) and health probes at zero cost, optimized with extracted `jarmode=tools` layers, `SerialGC`, and `-Xmx128m` to run reliably within 512 MB RAM ([ADR-0003](docs/adr/0003-supabase-session-pooler-and-koyeb-512mb.md)). |
| **Supabase Free Tier** *(PostgreSQL 16)* | Managed PostgreSQL 16 accessed via **Supavisor IPv4 Session Pooler (`:5432`)** — explicitly chosen over direct DB hosts (IPv6-only) and Transaction Pooler (`:6543`, which breaks Flyway session locks and Hibernate prepared statements). |
| **Vercel Free Tier** *(Frontend + BFF)* | Zero-cost global edge hosting for `https://my-paysplit.vercel.app` with serverless BFF Route Handlers (`maxDuration = 60`) bridging Koyeb cold starts cleanly. |

### 5. Developer, Contract & Quality Tools
| Tool | Why We Chose It |
| :--- | :--- |
| **`springdoc-openapi` 3.2.1 + `openapi-typescript`** | Publishes live OpenAPI 3.1 docs (`/v3/api-docs` & `/swagger-ui.html`) that directly generate the frontend's TypeScript types. |
| **JUnit 5 + Testcontainers + WireMock + Checkstyle (`14.5.0`)** | Tests ledger locking and Flyway migrations against real PostgreSQL 16 containers, simulates Paystack/Dojah/Brevo HTTP & webhook edge cases deterministically, and enforces a zero-violation Checkstyle build gate. |
| **Maven Wrapper (`./mvnw`) + Docker Compose + GitHub Actions** | Ensures one-command reproducibility across local machines and CI without pre-installed global build tools. |
