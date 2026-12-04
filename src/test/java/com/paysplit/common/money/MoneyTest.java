package com.paysplit.common.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void addsAndSubtractsMatchingCurrenciesInMinorUnits() {
        Money salary = Money.ofMinor(60_000_000L, Money.NGN); // ₦600,000.00
        Money transfer = Money.ofMinor(10_000_000L, Money.NGN); // ₦100,000.00

        assertThat(salary.add(transfer).amountMinor()).isEqualTo(70_000_000L);
        assertThat(salary.subtract(transfer).amountMinor()).isEqualTo(50_000_000L);
    }

    @Test
    void rejectsCurrencyMismatches() {
        Money ngn = Money.ofMinor(1000L, "NGN");
        Money usd = Money.ofMinor(1000L, "USD");

        assertThatThrownBy(() -> ngn.add(usd)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ngn.subtract(usd)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void percentageUsesFloorRoundingSoAllocationsNeverExceedAvailableFunds() {
        Money base = Money.ofMinor(100L, Money.NGN); // ₦1.00 = 100 kobo
        // 33.33% (3333 bps) * 3 would be 99.99 kobo -> floor yields 33 kobo each = 99 kobo <= 100
        Money slice = base.percentageOf(3333L);
        assertThat(slice.amountMinor()).isEqualTo(33L);
        assertThat(slice.amountMinor() * 3L).isLessThanOrEqualTo(base.amountMinor());
    }

    @Test
    void rejectsInvalidBasisPointsAndOverflow() {
        Money ngn = Money.ofMinor(10_000L, Money.NGN);
        assertThatThrownBy(() -> ngn.percentageOf(-1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ngn.percentageOf(10_001L)).isInstanceOf(IllegalArgumentException.class);

        Money huge = Money.ofMinor(Long.MAX_VALUE, Money.NGN);
        assertThatThrownBy(() -> huge.add(Money.ofMinor(1L, Money.NGN)))
                .isInstanceOf(ArithmeticException.class);
    }
}
