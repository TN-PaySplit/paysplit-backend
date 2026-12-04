package com.paysplit.common.money;

import java.util.Objects;

/**
 * Immutable monetary value represented strictly in integer minor units (e.g., kobo for NGN).
 */
public record Money(long amountMinor, String currency) {

    public static final String NGN = "NGN";
    private static final long MAX_BASIS_POINTS = 10_000L;

    public Money {
        if (currency == null || currency.isBlank() || currency.length() != 3) {
            throw new IllegalArgumentException("Currency must be a valid 3-letter ISO-4217 code");
        }
        currency = currency.toUpperCase();
    }

    public static Money ofMinor(long amountMinor, String currency) {
        return new Money(amountMinor, currency);
    }

    public static Money zero(String currency) {
        return new Money(0L, currency);
    }

    public Money add(Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(this.amountMinor, other.amountMinor), this.currency);
    }

    public Money subtract(Money other) {
        requireSameCurrency(other);
        return new Money(Math.subtractExact(this.amountMinor, other.amountMinor), this.currency);
    }

    /**
     * Computes floor(amountMinor * basisPoints / 10_000) without floating-point arithmetic,
     * ensuring percentage allocations never exceed available funds due to rounding.
     */
    public Money percentageOf(long basisPoints) {
        if (basisPoints < 0L || basisPoints > MAX_BASIS_POINTS) {
            throw new IllegalArgumentException("Basis points must be between 0 and 10000");
        }
        if (this.amountMinor < 0L) {
            throw new IllegalStateException("Cannot compute percentage of a negative monetary amount");
        }
        long scaled = Math.multiplyExact(this.amountMinor, basisPoints);
        return new Money(Math.floorDiv(scaled, MAX_BASIS_POINTS), this.currency);
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other money must not be null");
        if (!this.currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                    "Currency mismatch: " + this.currency + " vs " + other.currency);
        }
    }
}
