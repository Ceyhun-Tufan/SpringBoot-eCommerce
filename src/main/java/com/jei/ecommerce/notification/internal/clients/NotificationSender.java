package com.jei.ecommerce.notification.internal.clients;

import java.util.Map;

/** Port abstracting outbound notification delivery (SES, SendGrid, SMTP, or structured logger). */
public interface NotificationSender {

  void sendEmail(String recipientEmail, String template, String subject, Map<String, Object> payload);
}
