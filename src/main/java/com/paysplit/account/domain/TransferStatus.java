package com.paysplit.account.domain;

public enum TransferStatus {
    INITIATED,
    PENDING,
    RETRYING,
    SUCCESS,
    FAILED,
    REVERSED
}
