package com.jei.ecommerce.notification.api;

import java.util.List;
import java.util.UUID;

public interface NotificationQueryPort {

  List<NotificationRecord> findByUserId(UUID userId);
}
