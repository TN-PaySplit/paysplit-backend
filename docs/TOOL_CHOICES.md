# PaySplit — Tool & Architecture Choices

This living document records and justifies every language, framework, sandbox, database, and platform choice across **TN-PaySplit** (`paysplit-backend` + `paysplit-frontend`).

## Core Stack
- **Java 21 LTS + Spring Boot 4.2.0 (Maven):** Long-term support JVM with Virtual Threads (`spring.threads.virtual.enabled=true`) for concurrent external HTTP calls without reactive complexity. Spring Boot 4.2.0 was chosen over Spring Boot 3.5.x for modular starters, native Jackson 3 (`tools.jackson.*`), and Spring Security 7.
- **Next.js 16 (App Router) + React 19 + TypeScript (Strict) + pnpm:** Modern server/client hybrid rendering, strict compile-time safety (`strict: true`, `noUncheckedIndexedAccess: true`), and a built-in same-origin BFF proxy (`/api/proxy/*`) eliminating cross-site cookie issues between Vercel and Koyeb while keeping JWTs in `HttpOnly; Secure; SameSite=Lax` cookies (`ps_session` and `ps_admin_session`).
- **Tailwind CSS v4 + Radix UI / shadcn/ui:** CSS-first `@theme` tokens map directly from the PaySplit Figma file (`lvhOGOmnrBQYJDRNdbIP9D`), paired with WCAG 2.2 AA accessible primitives.

## Data, Persistence & Background Jobs
- **Supabase PostgreSQL 16 (Supavisor IPv4 Session Pooler, Port `5432`) + Flyway (`V1`–`V7`):** ACID guarantees for `SELECT ... FOR UPDATE` locking and double-entry ledger invariants (`SALARY_DEPOSIT`, `SPLIT_ALLOCATION`, `SPLIT_PAYOUT_HOLD`, `SPLIT_PAYOUT_SETTLED`, `SPLIT_PAYOUT_REVERSED`, `WALLET_MOVE_TO_SALARY`). Port `5432` Session Mode is chosen over Port `6543` Transaction Mode because Flyway migrations and Hibernate prepared statements require session-level connection stability.
- **ShedLock (JDBC):** Prevents duplicate scheduled job execution (payday reminder / transfer reconciliation / split stale recovery) across restarts/overlaps without Redis.
- **Caffeine + Bucket4j:** Bounded in-memory caching (bank lists, NUBAN lookup) and API rate limiting with zero external Redis cost or RAM overhead.
- **OpenPDF (`3.0.7`, Java 21) + Streaming RFC-4180 CSV:** Generates deterministic transaction receipts and account statements with minimal memory footprint (avoiding headless Chromium RAM overhead on Koyeb's 512 MB tier) and neutralizes CSV formula-injection payloads.

## External Sandboxes & Operations (Behind Hexagonal Ports)
- **Paystack (Test Mode):** Dedicated virtual account provisioning, Nigerian bank list / NUBAN account lookup, HMAC-SHA512 verified webhook ingestion (`webhook_events`), and idempotent beneficiary transfers (`SPLIT_PAYOUT_HOLD` -> `SETTLED`/`REVERSED`).
- **Dojah (Sandbox) + International Port:** Nigerian BVN/NIN identity verification and selfie/liveness check routed behind `VerificationProvider` + `RegionRouter`, paired with Admin manual KYC review and masked identifier storage (`MaskingUtils` + SHA-256 hash).
- **Brevo & Resend (Free Tier HTTPS Email):** REST-based transactional email delivery behind `EmailProvider` via `RoutingEmailProvider`. Brevo (`/v3/smtp/email`, 300 emails/day free) allows verified individual sender addresses to deliver real OTP and notification emails to any recipient without purchasing a custom DNS domain (avoiding Resend's domain-verification restriction for free public assessment deployments and SMTP port blocks on PaaS hosts), while keeping Resend (`/emails`) supported as an optional provider.
- **Isolated Admin Console & Test Pay-In Engine:** Strictly RBAC-isolated `/api/v1/admin/**` endpoints supporting platform KPIs, customer compliance review/suspension (with refresh-token family revocation), global transactions, immutable `audit_logs`, webhook triage, and idempotent `admin_test_payins` simulation.

## Hosting & Observability
- **Vercel Free Tier** (frontend) + **Koyeb Free Tier** (backend Docker image using extracted Spring Boot `jarmode=tools` JAR layout, bounded Hibernate query plan cache, and `-Xms32m -Xmx128m -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -Xss256k -XX:TieredStopAtLevel=1 -XX:+UseSerialGC`) + **Supabase Free Tier** (PostgreSQL).
- **OpenAPI 3.1 (`springdoc-openapi` 3.2.1 + `openapi-typescript`):** Single source of truth linking backend controllers to frontend TypeScript types.
