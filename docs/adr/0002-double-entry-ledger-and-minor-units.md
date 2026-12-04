# ADR-0002: Double-Entry Ledger, Integer Minor Units & Two-Phase Payout

- **Status:** Accepted
- **Date:** 2026-12-04

## Context
Floating-point math causes rounding drift, and holding database row locks during external Paystack HTTP transfer calls risks connection pool exhaustion and double-spending under concurrent `Run Now` or webhook retries.

## Decision
1. Represent all money in `long` integer minor units (`kobo`) with explicit `NGN` currency; store split percentages in integer basis points (`bps`) using `floor` against the original confirmed salary deposit amount.
2. Derive all balances from immutable double-entry `ledger_entries` (`SUM(DEBIT) == SUM(CREDIT)`).
3. Execute splits in two phases: Phase A locks `USER_SALARY_AVAILABLE` + `salary_deposit` (`SELECT ... FOR UPDATE`), posts internal allocations and `USER_PENDING_PAYOUT` reservations, and commits; Phase B dispatches idempotent Paystack HTTP transfers outside the DB lock; Phase C finalizes or posts compensating reversals via webhook/reconciliation.

## Consequences
- Zero floating-point loss and zero allocations exceeding available funds.
- Concurrent `Run Now` and duplicate webhooks cannot double-disburse.
