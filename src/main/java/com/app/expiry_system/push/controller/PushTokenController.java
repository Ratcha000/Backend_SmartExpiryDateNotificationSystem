package com.app.expiry_system.push.controller;

import com.app.expiry_system.auth.security.AppUserPrincipal;
import com.app.expiry_system.push.dto.PushTokenRequest;
import com.app.expiry_system.push.service.PushNotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/push-tokens")
@Tag(name = "Push Tokens")
@SecurityRequirement(name = "bearerAuth")
public class PushTokenController {

    private final PushNotificationService pushNotificationService;

    public PushTokenController(PushNotificationService pushNotificationService) {
        this.pushNotificationService = pushNotificationService;
    }

    @PostMapping
    @Operation(summary = "Register this device's Expo push token for the current user",
            description = "Roles: Manager, Employee")
    public ResponseEntity<Void> register(@Valid @RequestBody PushTokenRequest request,
                                         @AuthenticationPrincipal AppUserPrincipal principal) {
        pushNotificationService.register(request, principal.getUser());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/unregister")
    @Operation(summary = "Stop sending push notifications to this device (call before logout)",
            description = "Roles: Manager, Employee")
    public ResponseEntity<Void> unregister(@Valid @RequestBody PushTokenRequest request,
                                           @AuthenticationPrincipal AppUserPrincipal principal) {
        pushNotificationService.unregister(request, principal.getUser());
        return ResponseEntity.noContent().build();
    }
}
