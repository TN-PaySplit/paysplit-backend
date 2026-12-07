# PaySplit Backend Architecture

## Style: Modular Monolith with Hexagonal (Ports & Adapters) Boundaries

PaySplit runs as a single Spring Boot 4.2.0 modular monolith deployed on Koyeb Free Tier (512 MB RAM) and backed by Supabase PostgreSQL 16.

### Why Modular Monolith
1. **Single-Transaction Financial Integrity:** Double-entry ledger postings, `SELECT ... FOR UPDATE` account locks, split execution records, and idempotency records commit atomically in PostgreSQL.
2. **Free-Tier Fit:** Zero inter-service network overhead and tight memory control inside a 512 MB container.
3. **Strict Vendor Isolation:** Domain packages define ports (`VerificationProvider`, `PaymentProvider`, `EmailProvider`) while `com.paysplit.integration.*` isolates Paystack, Dojah, International, Brevo, and Resend adapters.

### Domain Modules (`com.paysplit.*`)
- `common`: `Money` (integer kobo + basis-point `floor`), `GlobalExceptionHandler` (RFC 9457 `ProblemDetail`), stateless `SecurityConfig`, `MaskingUtils`, `CacheConfig`, `ShedLockConfig`.
- `auth`, `kyc`, `account`, `destination`, `split`, `ledger`, `transfer`, `transaction`, `dashboard`, `notification`, `audit`, `admin`.
- `integration`: `paystack`, `dojah`, `international`, `brevo`, `resend`.
