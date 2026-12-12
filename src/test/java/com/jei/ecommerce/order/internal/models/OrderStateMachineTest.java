package com.jei.ecommerce.order.internal.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jei.ecommerce.order.internal.exceptions.InvalidOrderStateException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

  private static final ShippingAddress SAMPLE_ADDRESS =
      new ShippingAddress("Ada Lovelace", "10 Downing St", null, "London", null, "SW1A 2AA", "gb");

  @Test
  void allowsValidLifecycleTransitionsAndNormalizesCountryCode() {
    Order order = Order.createPending(UUID.randomUUID(), "usd", SAMPLE_ADDRESS);
    order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Keyboard", "KB-1", 15000L, 2);

    assertThat(order.getCurrency()).isEqualTo("USD");
    assertThat(order.getShippingAddress().countryCode()).isEqualTo("GB");
    assertThat(order.getSubtotalMinor()).isEqualTo(30000L);
    assertThat(order.getTotalMinor()).isEqualTo(30000L);
    assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

    order.markPaid();
    assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);

    order.markFulfilled();
    assertThat(order.getStatus()).isEqualTo(OrderStatus.FULFILLED);

    order.markRefunded();
    assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
  }

  @Test
  void rejectsInvalidTransitions() {
    Order paidOrder = Order.createPending(UUID.randomUUID(), "USD", SAMPLE_ADDRESS);
    paidOrder.markPaid();

    assertThatThrownBy(() -> paidOrder.cancel("Too late"))
        .isInstanceOf(InvalidOrderStateException.class);
    assertThatThrownBy(paidOrder::markPaid).isInstanceOf(InvalidOrderStateException.class);

    Order cancelledOrder = Order.createPending(UUID.randomUUID(), "USD", SAMPLE_ADDRESS);
    cancelledOrder.cancel("Changed mind");

    assertThat(cancelledOrder.getCancellationReason()).isEqualTo("Changed mind");
    assertThatThrownBy(cancelledOrder::markPaid).isInstanceOf(InvalidOrderStateException.class);
    assertThatThrownBy(cancelledOrder::markFulfilled).isInstanceOf(InvalidOrderStateException.class);
    assertThatThrownBy(cancelledOrder::markRefunded).isInstanceOf(InvalidOrderStateException.class);
  }
}
