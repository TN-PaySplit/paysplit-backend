---
name: double-entry-ledger-and-splits
description: Use when implementing or modifying money types, ledger accounts, journal postings, wallet balances, split rules, automatic splits, manual Run Now, wallet-to-salary movements, or transfer reversals.
---

# Double-Entry Ledger & Split Execution Standards

PaySplit's financial correctness is a primary graded requirement. Follow these exact invariants on every money or split change.

## 1. Money & Percentage Arithmetic
- Represent every amount as `long` integer minor units (`kobo` for `NGN`) paired with explicit `Currency` (`"NGN"`). Never use `float`, `double`, or unscaled decimals.
- Store percentages in integer **basis points** (`bps`, where `100.00% = 10_000`, `10.50% = 1_050`).
- Calculate percentage allocations using integer `floor` against the **original confirmed salary deposit amount**:
  `requestedMinor = Math.floorDiv(Math.multiplyExact(baseSalaryMinor, bps), 10_000L)`
- Never reduce the percentage base after a higher-priority rule runs.

## 2. Double-Entry Ledger Posting Protocol
- Balances are **derived from `ledger_entries`**, never blindly mutated in place.
- Every `ledger_transaction` MUST:
  1. Carry a unique `idempotency_key`.
  2. Have at least 2 `ledger_entries` with `amount_minor > 0`.
  3. Satisfy `SUM(DEBIT) == SUM(CREDIT)` inside the same database transaction.
- Never overwrite or delete historical `ledger_transactions` or `ledger_entries`. Failed transfers or refunds post compensating reversal entries. See [ledger-posting-matrix.md](./references/ledger-posting-matrix.md).

## 3. Split Rules & Execution Algorithm
1. **1-Rule-Per-Destination:** Reject creating a second active/non-deleted rule for any Wallet or Beneficiary; direct callers to reconfigure the existing rule.
2. **Save-Time Validation:** Reject saving/activating rules if `SUM(active percentage bps) > 10_000`.
3. **Locking:** Acquire `SELECT ... FOR UPDATE` on the user's `USER_SALARY_AVAILABLE` ledger account and target `salary_deposit` row before reading balances or evaluating rules.
4. **Deterministic Order:** Load `ACTIVE` rules ordered by `priority ASC, created_at ASC`.
5. **Insufficient Funds Handling:**
   - If `requestedMinor <= remainingAvailableMinor`: allocate full `requestedMinor` and decrement `remainingAvailableMinor`.
   - If `requestedMinor > remainingAvailableMinor`: do NOT partially fill. Record `SplitExecutionItem(status = SKIPPED_INSUFFICIENT_FUNDS, requestedMinor, availableMinor)` and continue evaluating subsequent rules.
6. **Two-Phase Payout (No Long DB Locks):**
   - **Phase A (Single ACID DB Tx):** Post Wallet allocations (`USER_SALARY_AVAILABLE -> USER_WALLET:{id}`), reserve Beneficiary payouts (`USER_SALARY_AVAILABLE -> USER_PENDING_PAYOUT`), persist `split_execution` + immutable `split_execution_items` (snapshotting destination & rule details), decrement `salary_deposit.unallocated_amount_minor`, and insert `external_transfers` (`INITIATED`) with deterministic reference `split-{execId}-item-{itemId}`.
   - **Phase B (Outside DB Tx):** Call `PaymentProvider.initiateTransfer(...)` for each `INITIATED` transfer.
   - **Phase C (Webhook / Reconciliation):** On `SUCCESS`, post `USER_PENDING_PAYOUT -> SYSTEM_EXTERNAL_PAYOUT`. On terminal `FAILED`/`REVERSED`, post compensating `USER_PENDING_PAYOUT -> USER_SALARY_AVAILABLE`.
7. **Remainder & Wallet Returns:**
   - Unallocated salary remainder stays in `USER_SALARY_AVAILABLE`.
   - `WALLET_TO_SALARY` transfers move funds from `USER_WALLET:{id}` to `USER_SALARY_AVAILABLE` without creating a `salary_deposit` row, so returned funds are never re-split.

## Verification Checklist
- [ ] All monetary tests assert exact kobo totals and `SUM(DEBIT) == SUM(CREDIT)`.
- [ ] Concurrent `Run Now` + webhook tests verify zero double-allocation.
- [ ] Editing/deleting a rule or destination does not alter historical `split_execution_items`.
