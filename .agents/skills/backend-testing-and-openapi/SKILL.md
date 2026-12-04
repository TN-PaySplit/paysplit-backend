---
name: backend-testing-and-openapi
description: Use when writing backend unit/integration/contract tests or modifying REST controllers, DTOs, or OpenAPI annotations in paysplit-backend.
---

# Backend Testing & OpenAPI Contract Standards

## 1. Test Pyramid
1. **Pure Domain Unit Tests (`*Test.java`):**
   - Test money minor-unit arithmetic, basis-point percentage `floor` rounding, priority ordering + `created_at` tie-breakers, `SKIPPED_INSUFFICIENT_FUNDS`, remainder retention, and `WALLET_TO_SALARY` exclusion.
2. **PostgreSQL Integration Tests (`*IT.java` with Testcontainers):**
   - Run full Flyway migrations against real PostgreSQL 16.
   - Verify double-entry balance invariants (`SUM(DEBIT) == SUM(CREDIT)`), partial unique index (`uq_split_rules_active_destination`), and **concurrent `Run Now` + webhook race conditions** (proving zero double-allocation).
3. **Provider Contract Tests (WireMock):**
   - Test Paystack DVA, NUBAN lookup, transfer initiation, `x-paystack-signature` webhooks, and timeout/uncertain-response reconciliation without live network calls.
   - Test Dojah BVN/NIN + liveness verification and error states.
4. **Web & Security Slice Tests (`@WebMvcTest`):**
   - Verify RFC 9457 `ProblemDetail` validation responses, `@RequiresKycApproved` 403 gating, and Admin vs. Customer RBAC separation.

## 2. OpenAPI 3.1 Single Source of Truth
- Annotate controllers/records cleanly for `springdoc-openapi` 3.x (zero raw `Map<String, Object>` responses).
- Ensure `/v3/api-docs` generates cleanly without Jackson 3 serialization errors.
- Export updated OpenAPI JSON (`docs/openapi.json` or fetched from local backend) whenever API contracts change so `paysplit-frontend` can regenerate TypeScript types.

## Verification Checklist
- [ ] `./mvnw verify` (unit + integration tests) passes with zero skipped financial assertions.
- [ ] `/v3/api-docs` renders valid OpenAPI JSON in test verification.
