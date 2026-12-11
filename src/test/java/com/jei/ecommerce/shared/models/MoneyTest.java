package com.jei.ecommerce.shared.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MoneyTest {

  @Test
  void normalizesCurrencyAndComputesExactMinorUnitArithmetic() {
    Money unitPrice = Money.ofMinor(1999, "usd");
    Money shipping = Money.ofMinor(501, "USD");

    assertThat(unitPrice.currency()).isEqualTo("USD");
    assertThat(unitPrice.add(shipping)).isEqualTo(Money.ofMinor(2500, "USD"));
    assertThat(unitPrice.multiply(3)).isEqualTo(Money.ofMinor(5997, "USD"));
    assertThat(unitPrice.subtract(shipping)).isEqualTo(Money.ofMinor(1498, "USD"));
    assertThat(Money.zero("EUR").isZero()).isTrue();
  }

  @Test
  void rejectsInvalidCurrencyOrCurrencyMismatch() {
    assertThatThrownBy(() -> Money.ofMinor(100, "INVALID"))
        .isInstanceOf(IllegalArgumentException.class);

    Money usd = Money.ofMinor(100, "USD");
    Money eur = Money.ofMinor(100, "EUR");
    assertThatThrownBy(() -> usd.add(eur)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNegativeQuantityOrOverflow() {
    Money price = Money.ofMinor(Long.MAX_VALUE, "USD");

    assertThatThrownBy(() -> price.multiply(-1)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> price.add(Money.ofMinor(1, "USD")))
        .isInstanceOf(ArithmeticException.class);
  }
}
