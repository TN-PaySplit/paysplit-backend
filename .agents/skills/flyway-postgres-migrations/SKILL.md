---
name: flyway-postgres-migrations
description: Use when creating or modifying PostgreSQL tables, indexes, constraints, Flyway migration scripts, or JPA entities in paysplit-backend.
---

# Flyway & PostgreSQL Migration Standards

All schema changes flow exclusively through versioned Flyway SQL migrations. Hibernate `ddl-auto` MUST stay `validate`.

## Migration Rules

1. **Naming & Immutability**
   - Place scripts in `src/main/resources/db/migration/V{N}__{snake_case_description}.sql`.
   - Never edit a migration that has already been committed/applied—create a new `V{N+1}__...sql` migration.

2. **Database-Enforced Financial Invariants**
   - Monetary amounts: `BIGINT NOT NULL` (`amount_minor`) + `CHAR(3) NOT NULL DEFAULT 'NGN'`, with `CHECK (amount_minor > 0)` on `ledger_entries` and positive-amount checks where required.
   - 1-rule-per-destination constraint:
     ```sql
     CREATE UNIQUE INDEX uq_split_rules_active_destination
       ON split_rules (user_id, destination_type, destination_id)
       WHERE deleted_at IS NULL;
     ```
   - Webhook deduplication: `UNIQUE (provider, provider_event_id)` on `webhook_events`.
   - Idempotency guarantees: `UNIQUE (idempotency_key)` on `ledger_transactions` and `external_transfers`, and `UNIQUE (scope, idempotency_key)` on `idempotency_records`.

3. **Soft Deletes & Historical Traceability**
   - `wallets`, `beneficiaries`, and `split_rules` MUST use `deleted_at TIMESTAMPTZ` (soft delete), never hard-delete rows referenced by `ledger_transactions` or `split_execution_items`.
   - `ledger_transactions`, `ledger_entries`, `split_executions`, `split_execution_items`, and `audit_logs` are append-only/immutable.

4. **Supabase Session Pooler Compatibility**
   - Use standard PostgreSQL 16 DDL compatible with Supavisor Session Pooler (`:5432`).
   - Use `TIMESTAMPTZ` for all timestamps (stored in UTC) and `UUID` primary keys.

## Verification Checklist
- [ ] `spring.jpa.hibernate.ddl-auto` remains `validate`.
- [ ] Every foreign key column used in user queries or joins has an explicit index.
- [ ] Flyway + JPA validation passes against Testcontainers PostgreSQL (`./mvnw test`).
