package com.app.expiry_system.push.service;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.push.dto.PushTokenRequest;
import com.app.expiry_system.push.entity.PushToken;
import com.app.expiry_system.push.repository.PushTokenRepository;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PushNotificationService {

    private static final Pattern EXPO_TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[^\\]]+\\]$");

    private final PushTokenRepository pushTokenRepository;
    private final ExpoPushClient expoPushClient;

    public PushNotificationService(PushTokenRepository pushTokenRepository, ExpoPushClient expoPushClient) {
        this.pushTokenRepository = pushTokenRepository;
        this.expoPushClient = expoPushClient;
    }

    @Transactional
    public void register(PushTokenRequest request, AppUser currentUser) {
        String token = request.getToken().trim();
        if (!EXPO_TOKEN.matcher(token).matches()) {
            throw new IllegalArgumentException("Invalid Expo push token");
        }
        PushToken pushToken = pushTokenRepository.findByToken(token).orElseGet(PushToken::new);
        pushToken.setToken(token);
        pushToken.setUserId(currentUser.getId());
        pushToken.setPlatform(request.getPlatform() == null || request.getPlatform().isBlank()
                ? null
                : request.getPlatform().trim().toLowerCase());
        pushTokenRepository.save(pushToken);
    }

    /** Removes the token only if it belongs to the current user; unknown tokens are ignored. */
    @Transactional
    public void unregister(PushTokenRequest request, AppUser currentUser) {
        pushTokenRepository.findByToken(request.getToken().trim())
                .filter(pushToken -> pushToken.getUserId().equals(currentUser.getId()))
                .ifPresent(pushTokenRepository::delete);
    }

    /**
     * Pushes to every device of the user. Never throws: a failed push must not undo the
     * in-app notification that was already saved.
     */
    @Transactional
    public void sendToUser(String userId, String title, String body, Map<String, Object> data) {
        if (!expoPushClient.isEnabled()) {
            return;
        }
        List<String> tokens = pushTokenRepository.findByUserId(userId).stream()
                .map(PushToken::getToken)
                .toList();
        if (tokens.isEmpty()) {
            return;
        }
        List<String> unregistered = expoPushClient.send(tokens, title, body, data);
        if (!unregistered.isEmpty()) {
            pushTokenRepository.deleteByTokenIn(unregistered);
        }
    }
}
