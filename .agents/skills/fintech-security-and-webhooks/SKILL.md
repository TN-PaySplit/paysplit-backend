---
name: fintech-security-and-webhooks
description: Use when implementing or modifying authentication, JWT/refresh tokens, RBAC, KYC gating, Paystack/Dojah webhooks, idempotency keys, rate limiting, PII masking, or audit logs.
---

# Fintech Security, KYC Gating & Webhook Standards

## 1. Authentication & Role Isolation
- Use Spring Security 7 stateless `SecurityFilterChain` (`SessionCreationPolicy.STATELESS`).
- Keep Customer (`ROLE_CUSTOMER`, `/api/v1/**`) and Admin (`ROLE_ADMIN`, `/api/v1/admin/**`) authentication endpoints, JWT claims, and authorization rules strictly isolated.
- Issue short-lived JWT access tokens (15 min) + opaque rotating refresh tokens (7 days, stored as SHA-256 hashes in DB with token-family reuse detection).
- Hash passwords with `BCryptPasswordEncoder` (strength `12`).

## 2. Backend Eligibility & Anti-IDOR Enforcement
- Never rely on frontend UI hiding for eligibility. Enforce on the backend:
  - Email verification required before onboarding/profile endpoints.
  - `@RequiresKycApproved` + `@RequiresActiveSalaryAccount` on rule activation, manual `Run Now`, `Move to Salary Account`, and payout initiation.
  - Every query/mutation for Wallets, Beneficiaries, Split Rules, Split Executions, Transactions, and Statements MUST filter by the authenticated `userId`.
- Admin test salary pay-in MUST verify the target user has `kycStatus == APPROVED` AND `virtualAccountStatus == ACTIVE`.

## 3. Webhook Signature Verification & Deduplication
- **Paystack:** Compute HMAC-SHA512 over the **raw request body bytes** using `paystack.webhook-secret` (secret key) and verify against `x-paystack-signature` using `MessageDigest.isEqual`.
- **Dojah:** Verify provider signature/webhook secret against raw payload bytes using constant-time comparison.
- Persist `(provider, provider_event_id)` into `webhook_events` inside a transaction; if a unique constraint violation occurs, return `200 OK` immediately without re-processing.
- Handle out-of-order events safely (never regress a finalized `SUCCESS` or `APPROVED` state).

## 4. Idempotency, Rate Limiting, PII & Audit Logs
- Enforce `Idempotency-Key` header on `Run Now`, `Move to Salary Account`, and `Admin Pay-In`.
- Protect `/api/v1/auth/**`, `/api/v1/admin/auth/**`, OTP/email-resend, and financial mutation endpoints with Bucket4j rate limiting.
- Mask BVN, NIN, and bank account numbers in DTOs (`****6789`) and scrub PII/secrets from all logs.
- Write append-only `audit_logs` records for logins, password resets, KYC transitions, rule mutations, disbursements, `WALLET_TO_SALARY` moves, and all admin actions.

## Verification Checklist
- [ ] Unverified / KYC-pending users receive `403 Forbidden` on restricted financial endpoints.
- [ ] Cross-user IDOR attempts return `403`/`404`.
- [ ] Invalid webhook signatures return `401`/`403`; duplicate webhook deliveries return `200` without side effects.
