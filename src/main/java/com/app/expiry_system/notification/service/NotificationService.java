package com.app.expiry_system.notification.service;

import com.app.expiry_system.common.exception.ForbiddenException;
import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.notification.dto.NotificationResponse;
import com.app.expiry_system.notification.entity.AppNotification;
import com.app.expiry_system.notification.entity.NotificationType;
import com.app.expiry_system.notification.repository.AppNotificationRepository;
import com.app.expiry_system.push.service.PushNotificationService;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final int TITLE_MAX = 120;
    private static final int MESSAGE_MAX = 500;

    private final AppNotificationRepository notificationRepository;
    private final PushNotificationService pushNotificationService;

    public NotificationService(AppNotificationRepository notificationRepository,
                               PushNotificationService pushNotificationService) {
        this.notificationRepository = notificationRepository;
        this.pushNotificationService = pushNotificationService;
    }

    /** Saves an in-app notification and pushes it to the user's devices. */
    public AppNotification create(String restaurantId, String userId, NotificationType type, String title, String message) {
        return save(restaurantId, userId, type, title, message, null);
    }

    /**
     * Like {@link #create}, but does nothing when the user already has a notification with this dedupKey.
     * Used by schedulers that may run more than once for the same event.
     */
    public Optional<AppNotification> createOnce(String restaurantId, String userId, NotificationType type,
                                                String title, String message, String dedupKey) {
        if (notificationRepository.existsByUserIdAndDedupKey(userId, dedupKey)) {
            return Optional.empty();
        }
        return Optional.of(save(restaurantId, userId, type, title, message, dedupKey));
    }

    private AppNotification save(String restaurantId, String userId, NotificationType type, String title,
                                 String message, String dedupKey) {
        AppNotification notification = new AppNotification();
        notification.setRestaurantId(restaurantId);
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(truncate(title, TITLE_MAX));
        notification.setMessage(truncate(message == null ? "" : message, MESSAGE_MAX));
        notification.setRead(false);
        notification.setDedupKey(dedupKey);
        AppNotification saved = notificationRepository.save(notification);

        try {
            pushNotificationService.sendToUser(userId, saved.getTitle(), saved.getMessage(),
                    Map.of("type", type.name(), "notificationId", saved.getId()));
        } catch (Exception exception) {
            log.warn("Push for notification {} failed: {}", saved.getId(), exception.getMessage());
        }
        return saved;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    public List<NotificationResponse> getNotifications(AppUser currentUser) {
        return notificationRepository.findByUserId(currentUser.getId()).stream()
                .sorted(Comparator.comparing(AppNotification::getCreatedAt).reversed())
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public NotificationResponse markRead(String id, AppUser currentUser) {
        AppNotification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found"));
        if (!notification.getUserId().equals(currentUser.getId())) {
            throw new ForbiddenException("Unauthorized to access this notification");
        }
        notification.setRead(true);
        return toResponse(notificationRepository.save(notification));
    }

    public long countUnread(AppUser currentUser) {
        return notificationRepository.countByUserIdAndReadFalse(currentUser.getId());
    }

    @Transactional
    public int markAllRead(AppUser currentUser) {
        return notificationRepository.markAllReadByUserId(currentUser.getId());
    }

    private NotificationResponse toResponse(AppNotification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getRestaurantId(),
                notification.getUserId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
