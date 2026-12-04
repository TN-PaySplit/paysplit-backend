package com.paysplit.kyc.domain;

public enum VerificationStatus {
    NOT_STARTED,
    IN_PROGRESS,
    PENDING_REVIEW,
    ACTION_REQUIRED,
    APPROVED,
    REJECTED,
    RE_VERIFICATION_REQUIRED
}
