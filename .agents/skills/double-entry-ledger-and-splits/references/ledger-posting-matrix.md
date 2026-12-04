# PaySplit Double-Entry Ledger Posting Matrix

All ledger accounts follow normal balance conventions (`ASSET` / `EXPENSE` / `CLEARING` vs. `LIABILITY` / `SYSTEM` settlement). Every `ledger_transaction` MUST satisfy `SUM(DEBIT) == SUM(CREDIT)`.

| Transaction Type | Trigger | Debit Account | Credit Account | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `SALARY_RECEIPT` | Confirmed Paystack DVA pay-in webhook | `SYSTEM_SETTLEMENT` | `USER_SALARY_AVAILABLE` | Also creates a splittable `salary_deposit` record (`unallocated_amount_minor = amount_minor`). |
| `WALLET_ALLOCATION` | Split rule targeting internal Wallet (Phase A) | `USER_SALARY_AVAILABLE` | `USER_WALLET:{walletId}` | Instant internal settlement inside Phase A DB transaction. |
| `BENEFICIARY_RESERVATION` | Split rule targeting external Beneficiary (Phase A) | `USER_SALARY_AVAILABLE` | `USER_PENDING_PAYOUT` | Locks funds immediately before external Paystack call so concurrent runs cannot double-spend. |
| `BENEFICIARY_SETTLEMENT` | Paystack `transfer.success` webhook / verify | `USER_PENDING_PAYOUT` | `SYSTEM_EXTERNAL_PAYOUT` | Finalizes outbound external payout. |
| `BENEFICIARY_REVERSAL` | Terminal Paystack `transfer.failed` / `transfer.reversed` | `USER_PENDING_PAYOUT` | `USER_SALARY_AVAILABLE` | Compensating entry restoring failed payout funds to Salary Account without overwriting history. |
| `WALLET_TO_SALARY` | User `Move to Salary Account` (FR-11) | `USER_WALLET:{walletId}` | `USER_SALARY_AVAILABLE` | Internal move only; does **not** create a `salary_deposit` row (excluded from re-splitting). |
| `FEE_CHARGE` | Applicable fee on movement/transfer (if any) | `USER_SALARY_AVAILABLE` or `USER_WALLET:{walletId}` | `SYSTEM_FEE_REVENUE` | Explicitly itemized in transaction detail & receipt. |
