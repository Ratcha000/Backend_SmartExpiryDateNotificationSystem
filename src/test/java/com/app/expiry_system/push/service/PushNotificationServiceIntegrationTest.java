package com.app.expiry_system.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.push.dto.PushTokenRequest;
import com.app.expiry_system.push.repository.PushTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"app.push.enabled=false", "app.expiry-alert.enabled=false"})
@ActiveProfiles("dev")
@Transactional
class PushNotificationServiceIntegrationTest {

    private static final String TOKEN = "ExponentPushToken[abc123]";

    @Autowired private PushNotificationService pushNotificationService;
    @Autowired private PushTokenRepository pushTokenRepository;
    @Autowired private AppUserRepository appUserRepository;

    private AppUser alice;
    private AppUser bob;

    @BeforeEach
    void setUp() {
        alice = user("push-alice");
        bob = user("push-bob");
    }

    @Test
    void registeringTheSameDeviceTwiceKeepsOneRow() {
        pushNotificationService.register(request(TOKEN, "android"), alice);
        pushNotificationService.register(request(TOKEN, "android"), alice);

        assertEquals(1, pushTokenRepository.findByUserId(alice.getId()).size());
    }

    @Test
    void signingInWithAnotherAccountMovesTheDevice() {
        pushNotificationService.register(request(TOKEN, "ios"), alice);
        pushNotificationService.register(request(TOKEN, "ios"), bob);

        assertTrue(pushTokenRepository.findByUserId(alice.getId()).isEmpty());
        assertEquals(1, pushTokenRepository.findByUserId(bob.getId()).size());
    }

    @Test
    void rejectsTokensThatAreNotExpoTokens() {
        assertThrows(IllegalArgumentException.class,
                () -> pushNotificationService.register(request("not-a-token", "android"), alice));
    }

    @Test
    void usersCanOnlyUnregisterTheirOwnDevice() {
        pushNotificationService.register(request(TOKEN, "android"), alice);

        pushNotificationService.unregister(request(TOKEN, null), bob);
        assertEquals(1, pushTokenRepository.findByUserId(alice.getId()).size());

        pushNotificationService.unregister(request(TOKEN, null), alice);
        assertTrue(pushTokenRepository.findByUserId(alice.getId()).isEmpty());
    }

    private PushTokenRequest request(String token, String platform) {
        PushTokenRequest request = new PushTokenRequest();
        request.setToken(token);
        request.setPlatform(platform);
        return request;
    }

    private AppUser user(String name) {
        AppUser u = new AppUser();
        u.setEmail(name + "@test.com");
        u.setPasswordHash("hash");
        u.setDisplayName(name);
        u.setRole(UserRole.EMPLOYEE);
        return appUserRepository.save(u);
    }
}
