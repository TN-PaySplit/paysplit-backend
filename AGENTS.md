# PaySplit Backend — Engineering Rules (`TN-PaySplit/paysplit-backend`)

## Project Context
PaySplit is a personal-finance salary-splitter launching in Nigeria (`TN-PaySplit/paysplit-backend`, paired with `TN-PaySplit/paysplit-frontend`). Eligible KYC-verified users receive a dedicated virtual collection account; confirmed salary payments automatically trigger priority-ordered allocations to internal Wallets and external Beneficiaries backed by an immutable double-entry ledger.

## Verified Technology Stack
- **Runtime & Build:** Java 21 LTS (`<maven.compiler.release>21</maven.compiler.release>`), Maven Wrapper (`./mvnw`).
- **Framework:** Spring Boot 4.x (Spring Framework 7, Jakarta EE 11, native Jackson 3 `tools.jackson.*` — never `com.fasterxml.jackson.*` unless explicitly bridged).
- **Database & Migrations:** Supabase PostgreSQL 16 via **Supavisor IPv4 Session Pooler (port `5432`)**, Flyway (`spring.jpa.hibernate.ddl-auto=validate`). Never use Transaction Pooler port `6543` for Spring Boot/Flyway.
- **API & Docs:** REST (`/api/v1/...`), RFC 9457 `ProblemDetail`, `springdoc-openapi` 3.x.
- **Libraries & Hosting:** OpenPDF + RFC-4180 CSV, Caffeine, Bucket4j, ShedLock (JDBC), Koyeb Free Tier (512 MB RAM / 0.1 vCPU).

## Non-Negotiable Engineering Invariants
1. **Money Correctness:** Store and compute all money in integer minor units (`long` kobo, explicit ISO-4217 currency `NGN`). Zero `float`/`double`. Percentage rules use integer basis points (`bps`) with `floor` against the **original confirmed salary deposit amount**.
2. **Double-Entry Ledger:** Every financial movement posts a balanced journal transaction (`SUM(DEBIT) == SUM(CREDIT)`) with a unique `idempotency_key`. Ledger rows are immutable; failures and refunds post compensating reversal entries. Balances are derived from ledger records.
3. **Concurrency & Two-Phase Payout:** Acquire `SELECT ... FOR UPDATE` on the source `ledger_account` and `salary_deposit` before evaluating splits or moving Wallet funds. Commit internal allocations and `USER_PENDING_PAYOUT` reservations in Phase A, then execute external Paystack HTTP transfers **outside** DB locks in Phase B.
4. **Split Rules & Remainder:** Enforce max 1 active/non-deleted rule per destination via partial unique index. Evaluate active rules in `(priority ASC, created_at ASC)` order. Skip rules when remaining funds cannot cover the full requested amount (`SKIPPED_INSUFFICIENT_FUNDS`) and continue evaluating lower-priority rules. Remainder stays in the salary account. `WALLET_TO_SALARY` returns are excluded from future automatic or `Run Now` splits.
5. **Hexagonal Architecture:** Domain packages (`auth`, `kyc`, `account`, `destination`, `split`, `ledger`, `transfer`, `transaction`, `dashboard`, `notification`, `audit`, `admin`) MUST NEVER import Paystack, Dojah, or Resend adapters/SDKs. Only `com.paysplit.integration.*` communicates with external providers behind domain ports (`VerificationProvider`, `PaymentProvider`, `EmailProvider`).
6. **Security & Eligibility:** Strictly isolate `ROLE_CUSTOMER` and `ROLE_ADMIN`. Enforce `@RequiresKycApproved`, `@RequiresActiveSalaryAccount`, and resource ownership (`userId`) on every backend endpoint. Verify Paystack `x-paystack-signature` (HMAC-SHA512) and Dojah webhook signatures and deduplicate in `webhook_events`. Mask BVN, NIN, and bank account numbers in logs and DTOs. Never commit secrets.
7. **Koyeb 512 MB Hygiene:** Keep HikariCP pool small (`maximum-pool-size=5`), enable Virtual Threads (`spring.threads.virtual.enabled=true`), use BCrypt (cost 12), and avoid heavyweight runtime dependencies (no Chromium/Puppeteer).
8. **Verification Gate:** Run `./mvnw test` (or `./mvnw verify`) and confirm zero compilation warnings or test failures before completing any task.

## Skills & Subagent Index
- **Skills (`.agents/skills/`):**
  - `spring-boot-4-engineering` — Java 21, Boot 4, Jackson 3, Hexagonal boundaries, Koyeb tuning
  - `double-entry-ledger-and-splits` — Minor-unit math, locking, two-phase payout, ledger matrix
  - `flyway-postgres-migrations` — Versioned SQL migrations, partial unique indexes, Supavisor port 5432
  - `fintech-security-and-webhooks` — Auth, KYC gating, webhook signatures, idempotency, audit logs
  - `backend-testing-and-openapi` — Unit, Testcontainers, WireMock, OpenAPI 3.1 verification
  - `paysplit-pr-review-and-docs` — Pre-PR checks, ADRs (`docs/adr/`), `TOOL_CHOICES.md`
  - `supabase-postgres-best-practices` — Postgres indexing, query plans, locking
- **Security Reviewer Subagent:** `.agents/agents/fintech-security-reviewer.md`
