# PaySplit — Tool & Architecture Choices

This living document records and justifies every language, framework, sandbox, database, and platform choice across **TN-PaySplit** (`paysplit-backend` + `paysplit-frontend`).

## Core Stack
- **Java 21 LTS + Spring Boot 4.2.0 (Maven):** Long-term support JVM with Virtual Threads (`spring.threads.virtual.enabled=true`) for concurrent external HTTP calls without reactive complexity. Spring Boot 4.2.0 was chosen over Spring Boot 3.5.x (which reached OSS EOL in June 2026) for modular starters, native Jackson 3 (`tools.jackson.*`), and long-term security patches.
- **Next.js 16 (App Router) + React 19 + TypeScript (Strict) + pnpm:** Modern server/client hybrid rendering, strict compile-time safety, and a built-in same-origin BFF proxy (`/api/proxy/*`) that eliminates cross-site cookie issues between Vercel and Koyeb while keeping JWTs in `HttpOnly; Secure; SameSite=Lax` cookies.
- **Tailwind CSS v4 + Radix UI / shadcn/ui:** CSS-first `@theme` tokens map directly from the PaySplit Figma file (`lvhOGOmnrBQYJDRNdbIP9D`), paired with accessible WCAG 2.2 AA primitives.

## Data, Persistence & Background Jobs
- **Supabase PostgreSQL 16 (Supavisor IPv4 Session Pooler, Port `5432`) + Flyway:** ACID guarantees for `SELECT ... FOR UPDATE` locking and double-entry ledger invariants. Port `5432` Session Mode is chosen deliberately over Port `6543` Transaction Mode because Flyway migrations and Hibernate prepared statements fail under transaction-level connection recycling, and Supavisor provides IPv4 connectivity required by IPv4 PaaS hosts.
- **ShedLock (JDBC):** Prevents duplicate scheduled job execution across restarts/overlaps without requiring Redis.
- **Caffeine + Bucket4j:** Bounded in-memory caching (bank lists, NUBAN lookup) and rate limiting with zero external Redis cost or RAM overhead.
- **OpenPDF + Streaming CSV:** Generates deterministic receipts and statements with ~1.5 MB footprint (avoiding headless Chromium RAM explosion on Koyeb's 512 MB tier).

## External Sandboxes (Behind Hexagonal Ports)
- **Paystack (Test Mode):** Dedicated virtual account provisioning, Nigerian bank list / NUBAN account lookup, test pay-in webhook simulation (`x-paystack-signature` HMAC-SHA512), and idempotent beneficiary transfers.
- **Dojah (Sandbox):** Nigerian BVN/NIN identity verification and selfie/liveness check routed behind `VerificationProvider` + `RegionRouter`.
- **Resend (Free Tier):** REST-based transactional email delivery (avoids SMTP port blocks on free PaaS hosts).

## Hosting & Observability
- **Vercel Free Tier** (frontend) + **Koyeb Free Tier** (backend Docker image tuned with `-Xms128m -Xmx256m -XX:MaxMetaspaceSize=128m -XX:+UseSerialGC`) + **Supabase Free Tier** (PostgreSQL).
- **OpenAPI 3.1 (`springdoc-openapi` 3.2.1 + `openapi-typescript`):** Single source of truth linking backend controllers to frontend TypeScript types.
