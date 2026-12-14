package com.app.expiry_system.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.app.expiry_system.auth.security.AuthRateLimitFilter;
import com.app.expiry_system.common.ApiExceptionHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
        "app.market-price.refresh-on-startup=false",
        "app.market-price.retry-in-background=false",
        "app.push.enabled=false",
        "app.expiry-alert.enabled=false",
        "app.security.rate-limit.login-per-minute=8"
})
@ActiveProfiles("dev")
class SecurityHardeningIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PASSWORD = "password123";

    @Autowired private WebApplicationContext context;
    @Autowired private AuthRateLimitFilter rateLimitFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(rateLimitFilter)
                .apply(springSecurity())
                .build();
    }

    // ---- /api/users: no data from other restaurants, no self-promotion ---------------------

    @Test
    void listingUsers_onlyReturnsMembersOfTheCallersRestaurant() throws Exception {
        JsonNode managerA = register("MANAGER");
        createRestaurant(managerA);
        JsonNode managerB = register("MANAGER");
        createRestaurant(managerB);

        JsonNode members = body(mockMvc.perform(get("/api/users").header("Authorization", bearer(managerA)))
                .andExpect(status().isOk()));
        assertEquals(1, members.size());
        assertEquals(email(managerA), members.get(0).get("email").asText());

        String restaurantB = me(managerB).get("restaurantId").asText();
        mockMvc.perform(get("/api/users").param("restaurantId", restaurantB).header("Authorization", bearer(managerA)))
                .andExpect(status().isForbidden());
    }

    @Test
    void listingUsers_withoutARestaurant_isRefused() throws Exception {
        JsonNode loner = register("EMPLOYEE");
        mockMvc.perform(get("/api/users").header("Authorization", bearer(loner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void readingAUserOfAnotherRestaurant_looksLikeTheUserDoesNotExist() throws Exception {
        JsonNode managerA = register("MANAGER");
        createRestaurant(managerA);
        JsonNode stranger = register("MANAGER");

        mockMvc.perform(get("/api/users/" + id(stranger)).header("Authorization", bearer(managerA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("User not found"));
        mockMvc.perform(get("/api/users/" + id(managerA)).header("Authorization", bearer(managerA)))
                .andExpect(status().isOk());
    }

    @Test
    void employeeInARestaurant_cannotPromoteThemselvesToManager() throws Exception {
        JsonNode manager = register("MANAGER");
        String inviteCode = createRestaurant(manager).get("inviteCode").asText();
        JsonNode employee = register("EMPLOYEE");
        mockMvc.perform(post("/api/restaurants/join").header("Authorization", bearer(employee))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("inviteCode", inviteCode))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/users/" + id(employee)).header("Authorization", bearer(employee))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("role", "MANAGER"))))
                .andExpect(status().isForbidden());
        assertEquals("EMPLOYEE", me(employee).get("role").asText());
    }

    @Test
    void userWithoutARestaurant_canStillFixTheirRole() throws Exception {
        JsonNode user = register("EMPLOYEE");
        mockMvc.perform(put("/api/users/" + id(user)).header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("role", "MANAGER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    // ---- login: no account enumeration, lockout, per-IP limit ------------------------------

    @Test
    void unknownEmailAndWrongPassword_getTheSameAnswer() throws Exception {
        JsonNode user = register("EMPLOYEE");
        login("nobody-" + UUID.randomUUID() + "@test.com", PASSWORD, "10.0.0.1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid credentials"));
        login(email(user), "wrong-password", "10.0.0.1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid credentials"));
    }

    @Test
    void fiveWrongPasswords_lockTheAccountEvenForTheRightPassword() throws Exception {
        JsonNode user = register("EMPLOYEE");
        for (int i = 0; i < 5; i++) {
            // a different IP each time: the lock is per account, not per IP
            login(email(user), "wrong-password", "10.1.0." + i).andExpect(status().isBadRequest());
        }
        login(email(user), PASSWORD, "10.1.0.99")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    void successfulLogin_resetsTheFailureCount() throws Exception {
        JsonNode user = register("EMPLOYEE");
        for (int i = 0; i < 4; i++) {
            login(email(user), "wrong-password", "10.2.0.1").andExpect(status().isBadRequest());
        }
        login(email(user), PASSWORD, "10.2.0.2").andExpect(status().isOk());
        login(email(user), "wrong-password", "10.2.0.3").andExpect(status().isBadRequest());
        login(email(user), PASSWORD, "10.2.0.3").andExpect(status().isOk());
    }

    @Test
    void tooManyLoginRequestsFromOneIp_areRejectedBeforeCheckingThePassword() throws Exception {
        String ip = "10.3.0.1";
        for (int i = 0; i < 8; i++) {
            login("someone-" + i + "@test.com", PASSWORD, ip).andExpect(status().isBadRequest());
        }
        login("someone-else@test.com", PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Too many requests, please try again later"));
        // other clients are not affected
        login("someone-else@test.com", PASSWORD, "10.3.0.2").andExpect(status().isBadRequest());
    }

    // ---- errors do not leak internals -------------------------------------------------------

    @Test
    void malformedJson_isA400WithoutParserDetails() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request"));
    }

    @Test
    void unknownRoute_isA404() throws Exception {
        JsonNode user = register("EMPLOYEE");
        mockMvc.perform(get("/api/does-not-exist").header("Authorization", bearer(user)))
                .andExpect(status().isNotFound());
    }

    @Test
    void externalServiceErrors_hideTheUpstreamResponse() {
        var response = new ApiExceptionHandler().handleBadRequest(
                new IllegalArgumentException("KKU AI request failed: 401 {\"error\":\"invalid api key sk-123\"}"));
        assertEquals(400, response.getStatusCode().value());
        assertEquals("KKU AI request failed", response.getBody().get("message"));
    }

    @Test
    void unexpectedErrors_returnAGenericMessage() {
        var response = new ApiExceptionHandler().handleUnexpected(
                new IllegalStateException("could not execute statement; SQL [insert into users ...]"));
        assertEquals(500, response.getStatusCode().value());
        assertEquals("Internal server error", response.getBody().get("message"));
        assertTrue(!response.getBody().toString().contains("SQL"));
    }

    // ---- helpers ------------------------------------------------------------------------------

    private JsonNode register(String role) throws Exception {
        Map<String, String> request = Map.of(
                "email", "hardening-" + UUID.randomUUID() + "@test.com",
                "password", PASSWORD,
                "displayName", "Test " + role,
                "role", role);
        return body(mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isCreated()));
    }

    private JsonNode createRestaurant(JsonNode manager) throws Exception {
        return body(mockMvc.perform(post("/api/restaurants").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "Kitchen " + UUID.randomUUID()))))
                .andExpect(status().isCreated()));
    }

    private JsonNode me(JsonNode auth) throws Exception {
        return body(mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(auth)))
                .andExpect(status().isOk()));
    }

    private ResultActions login(String email, String password, String clientIp) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password)))
                .with(req -> {
                    req.setRemoteAddr(clientIp);
                    return req;
                });
        return mockMvc.perform(request);
    }

    private static String email(JsonNode auth) {
        return auth.get("user").get("email").asText();
    }

    private static String id(JsonNode auth) {
        return auth.get("user").get("id").asText();
    }

    private static String bearer(JsonNode auth) {
        return "Bearer " + auth.get("accessToken").asText();
    }

    private static JsonNode body(ResultActions result) throws Exception {
        return JSON.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String json(Object value) throws Exception {
        return JSON.writeValueAsString(value);
    }
}
