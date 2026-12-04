---
name: spring-boot-4-engineering
description: Use when creating or refactoring Spring Boot 4 controllers, services, configurations, DTOs, error handlers, or integration adapters in paysplit-backend.
---

# Spring Boot 4 Engineering Standards (PaySplit Backend)

Enforce Java 21, Spring Boot 4.x (Spring Framework 7 / Jakarta EE 11 / Jackson 3), Hexagonal package isolation, and Koyeb 512 MB free-tier operational constraints.

## Core Rules

1. **Java 21 & Constructor DI**
   - Use immutable Java `record` types for DTOs, commands, and value objects.
   - Always use constructor injection with `private final` fields; omit `@Autowired` on single-constructor beans.
   - Enable Virtual Threads (`spring.threads.virtual.enabled=true`) so blocking HTTP calls in integration adapters scale cleanly.

2. **Native Jackson 3 (`tools.jackson.*`)**
   - Spring Boot 4 uses Jackson 3 (`tools.jackson.databind.*`, `JsonMapper`, `@JacksonComponent`, `JsonMapperBuilderCustomizer`).
   - Do NOT import `com.fasterxml.jackson.databind.*` unless a third-party library explicitly requires it. See [spring-boot-4-pitfalls.md](./references/spring-boot-4-pitfalls.md).

3. **Hexagonal Package Boundaries**
   - Domain packages (`auth`, `kyc`, `account`, `destination`, `split`, `ledger`, `transfer`, `transaction`, `dashboard`, `notification`, `audit`, `admin`) define ports (`VerificationProvider`, `PaymentProvider`, `EmailProvider`) and domain models.
   - Only `com.paysplit.integration.*` (`paystack`, `dojah`, `international`, `resend`) implements those ports and imports vendor HTTP/SDK types.
   - Never inject vendor clients directly into controllers or domain services.

4. **REST API & RFC 9457 `ProblemDetail`**
   - Version customer routes under `/api/v1/...`, admin routes under `/api/v1/admin/...`, and webhooks under `/api/v1/webhooks/{provider}`.
   - Keep `@RestController` thin: validate `@Valid` request records, delegate to `@Service`, return typed response records.
   - Translate domain/validation/auth exceptions centrally via `@RestControllerAdvice` into RFC 9457 `ProblemDetail` (`code`, `message`, `fieldErrors`, `traceId`). Never leak stack traces or internal SQL details.

5. **Koyeb Free Tier (512 MB RAM / 0.1 vCPU)**
   - Keep HikariCP small (`maximum-pool-size: 5`, `minimum-idle: 1`).
   - Use Caffeine bounded caches (`maximumSize`) for bank lists / NUBAN resolution.
   - Never add heavy native/headless dependencies (e.g., Chromium/Puppeteer).

## Verification Checklist
- [ ] Zero `com.fasterxml.jackson.databind` imports in PaySplit code.
- [ ] Domain packages contain zero imports from `com.paysplit.integration`.
- [ ] All DTOs are Java `record`s with Jakarta Validation annotations.
- [ ] `./mvnw test` passes cleanly.
