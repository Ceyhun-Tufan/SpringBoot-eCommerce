package com.jei.ecommerce.notification.internal.repositories;

import com.jei.ecommerce.notification.internal.models.NotificationLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {

  boolean existsByEventKey(String eventKey);

  List<NotificationLog> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
