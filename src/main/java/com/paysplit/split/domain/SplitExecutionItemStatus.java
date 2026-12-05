package com.paysplit.split.domain;

public enum SplitExecutionItemStatus {
    COMPLETED,
    PENDING_TRANSFER,
    RETRYING,
    SKIPPED_INSUFFICIENT_FUNDS,
    FAILED,
    REVERSED
}
