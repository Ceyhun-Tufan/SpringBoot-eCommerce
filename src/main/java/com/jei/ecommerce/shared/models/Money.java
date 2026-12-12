package com.jei.ecommerce.shared.models;

import java.util.Currency;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable monetary value represented in integer minor units (e.g., cents) and ISO-4217 currency.
 */
public record Money(long amountMinor, String currency) {

  public Money {
    Objects.requireNonNull(currency, "currency must not be null");
    String normalized = currency.trim().toUpperCase(Locale.ROOT);
    Currency.getInstance(normalized);
    currency = normalized;
  }

  public static Money ofMinor(long amountMinor, String currency) {
    return new Money(amountMinor, currency);
  }

  public static Money zero(String currency) {
    return new Money(0L, currency);
  }

  public Money add(Money other) {
    assertSameCurrency(other);
    return new Money(Math.addExact(this.amountMinor, other.amountMinor), this.currency);
  }

  public Money subtract(Money other) {
    assertSameCurrency(other);
    return new Money(Math.subtractExact(this.amountMinor, other.amountMinor), this.currency);
  }

  public Money multiply(int quantity) {
    if (quantity < 0) {
      throw new IllegalArgumentException("quantity must not be negative");
    }
    return new Money(Math.multiplyExact(this.amountMinor, quantity), this.currency);
  }

  public boolean isNegative() {
    return amountMinor < 0;
  }

  public boolean isZero() {
    return amountMinor == 0;
  }

  public boolean isPositive() {
    return amountMinor > 0;
  }

  private void assertSameCurrency(Money other) {
    Objects.requireNonNull(other, "other money must not be null");
    if (!this.currency.equals(other.currency)) {
      throw new IllegalArgumentException(
          "Currency mismatch: %s vs %s".formatted(this.currency, other.currency));
    }
  }
}
