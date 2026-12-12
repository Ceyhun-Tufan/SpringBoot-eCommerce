package com.jei.ecommerce.notification.internal.services;

import com.jei.ecommerce.order.api.OrderCancelledEvent;
import com.jei.ecommerce.order.api.OrderPaidEvent;
import com.jei.ecommerce.order.api.OrderPlacedEvent;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

  public static final String TEMPLATE_ORDER_CONFIRMATION = "ORDER_CONFIRMATION";
  public static final String TEMPLATE_PAYMENT_RECEIPT = "PAYMENT_RECEIPT";
  public static final String TEMPLATE_ORDER_CANCELLED = "ORDER_CANCELLED";

  private final NotificationService notificationService;

  @ApplicationModuleListener
  public void onOrderPlaced(OrderPlacedEvent event) {
    notificationService.sendOrderNotification(
        "ORDER_PLACED:" + event.orderId(),
        event.userId(),
        TEMPLATE_ORDER_CONFIRMATION,
        "Order received: " + event.orderId(),
        Map.of(
            "orderId", event.orderId().toString(),
            "totalMinor", event.totalMinor(),
            "currency", event.currency()));
  }

  @ApplicationModuleListener
  public void onOrderPaid(OrderPaidEvent event) {
    notificationService.sendOrderNotification(
        "ORDER_PAID:" + event.orderId(),
        event.userId(),
        TEMPLATE_PAYMENT_RECEIPT,
        "Payment confirmed for order " + event.orderId(),
        Map.of(
            "orderId", event.orderId().toString(),
            "totalMinor", event.totalMinor(),
            "currency", event.currency()));
  }

  @ApplicationModuleListener
  public void onOrderCancelled(OrderCancelledEvent event) {
    String reason = event.reason() == null ? "CANCELLED" : event.reason();
    notificationService.sendOrderNotification(
        "ORDER_CANCELLED:" + event.orderId(),
        event.userId(),
        TEMPLATE_ORDER_CANCELLED,
        "Order cancelled: " + event.orderId(),
        Map.of(
            "orderId", event.orderId().toString(),
            "reason", reason));
  }
}
