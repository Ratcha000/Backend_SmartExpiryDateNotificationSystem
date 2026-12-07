package com.app.expiry_system.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.app.expiry_system.notification.entity.NotificationType;
import com.app.expiry_system.notification.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * End-to-end checks of the HTTP status contract the mobile client relies on:
 * 401 = token missing/invalid/expired (go to login), 403 = authenticated but not allowed.
 */
@SpringBootTest(properties = {
        "app.market-price.refresh-on-startup=false",
        "app.market-price.retry-in-background=false"
})
@ActiveProfiles("dev")
class AuthSecurityIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private NotificationService notificationService;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    // ---- 1. Access token -> 401 / 200 -------------------------------------------------------

    @Test
    void me_withoutToken_returns401Json() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void me_withMalformedToken_returns401() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired access token"));
    }

    @Test
    void me_withExpiredToken_returns401() throws Exception {
        String expired = Jwts.builder()
                .setSubject("someone@test.com")
                .claim("tokenType", "access")
                .setIssuedAt(Date.from(Instant.now().minusSeconds(3600)))
                .setExpiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void me_withRefreshTokenAsAccessToken_returns401() throws Exception {
        JsonNode auth = register("MANAGER");
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(auth.get("refreshToken").asText())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void me_withValidToken_returns200() throws Exception {
        JsonNode auth = register("MANAGER");
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(accessToken(auth))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(auth.get("user").get("email").asText()));
    }

    // ---- 2 + 4. Refresh rotation and logout ------------------------------------------------

    @Test
    void refresh_withGarbageToken_returns401() throws Exception {
        refresh("garbage").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void refresh_rotatesToken_andReuseOfOldTokenRevokesTheFamily() throws Exception {
        String original = register("EMPLOYEE").get("refreshToken").asText();

        JsonNode rotated = JSON.readTree(refresh(original).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String next = rotated.get("refreshToken").asText();
        assertNotEquals(original, next);

        // old token is now revoked -> 401, and that reuse revokes the newly issued token too
        refresh(original).andExpect(status().isUnauthorized());
        refresh(next).andExpect(status().isUnauthorized());
    }

    @Test
    void logout_revokesRefreshToken_andIsIdempotent() throws Exception {
        String refreshToken = register("EMPLOYEE").get("refreshToken").asText();

        logout(refreshToken);
        logout(refreshToken);
        logout("unknown-token");

        refresh(refreshToken).andExpect(status().isUnauthorized());
    }

    // ---- 3. Authenticated but not allowed -> 403 -------------------------------------------

    @Test
    void employeeUpdatingRestaurant_returns403() throws Exception {
        JsonNode manager = register("MANAGER");
        String created = mockMvc.perform(post("/api/restaurants")
                        .header("Authorization", bearer(accessToken(manager)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Security Test Kitchen\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String restaurantId = JSON.readTree(created).get("id").asText();

        JsonNode employee = register("EMPLOYEE");
        mockMvc.perform(put("/api/restaurants/" + restaurantId)
                        .header("Authorization", bearer(accessToken(employee)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void invalidInput_stillReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---- 7. Notifications ------------------------------------------------------------------

    @Test
    void unreadCount_andReadAll() throws Exception {
        JsonNode user = register("EMPLOYEE");
        String userId = user.get("user").get("id").asText();
        notificationService.create("restaurant-x", userId, NotificationType.values()[0], "t1", "m1");
        notificationService.create("restaurant-x", userId, NotificationType.values()[0], "t2", "m2");
        String token = bearer(accessToken(user));

        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        mockMvc.perform(patch("/api/notifications/read-all").header("Authorization", token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    // ---- helpers ---------------------------------------------------------------------------

    private JsonNode register(String role) throws Exception {
        String email = "sec-" + UUID.randomUUID() + "@test.com";
        String body = """
                {"email":"%s","password":"12345678","displayName":"Security Test","role":"%s"}
                """.formatted(email, role);
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = JSON.readTree(response);
        assertEquals(email, node.get("user").get("email").asText());
        return node;
    }

    private org.springframework.test.web.servlet.ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(java.util.Map.of("refreshToken", refreshToken))));
    }

    private void logout(String refreshToken) throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(java.util.Map.of("refreshToken", refreshToken))))
                .andExpect(status().isNoContent());
    }

    private static String accessToken(JsonNode auth) {
        return auth.get("accessToken").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
