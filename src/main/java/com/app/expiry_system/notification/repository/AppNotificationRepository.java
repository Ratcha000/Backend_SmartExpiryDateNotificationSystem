package com.app.expiry_system.notification.repository;

import com.app.expiry_system.notification.entity.AppNotification;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppNotificationRepository extends JpaRepository<AppNotification, String> {

    List<AppNotification> findByUserId(String userId);

    long countByUserIdAndReadFalse(String userId);

    boolean existsByUserIdAndDedupKey(String userId, String dedupKey);

    @Modifying
    @Query("update AppNotification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllReadByUserId(@Param("userId") String userId);
}
