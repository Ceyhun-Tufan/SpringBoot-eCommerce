package com.jei.ecommerce.notification.internal.clients;

import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class LoggingNotificationSender implements NotificationSender {

  @Override
  public void sendEmail(
      String recipientEmail, String template, String subject, Map<String, Object> payload) {
    log.info(
        "Dispatched email template='{}' to='{}' subject='{}' payload={}",
        template,
        recipientEmail,
        subject,
        payload);
  }
}
