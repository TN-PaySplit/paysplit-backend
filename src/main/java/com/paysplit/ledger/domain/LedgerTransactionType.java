package com.paysplit.ledger.domain;

public enum LedgerTransactionType {
    SALARY_DEPOSIT,
    SPLIT_ALLOCATION,
    SPLIT_PAYOUT_HOLD,
    SPLIT_PAYOUT_SETTLED,
    SPLIT_PAYOUT_REVERSED,
    WALLET_MOVE_TO_SALARY,
    MANUAL_ADJUSTMENT
}
