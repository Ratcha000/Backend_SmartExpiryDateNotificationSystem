package com.app.expiry_system.push.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Sends messages through the Expo Push Service (https://docs.expo.dev/push-notifications/sending-notifications/).
 * Expo accepts at most 100 messages per request.
 */
@Component
public class ExpoPushClient {

    private static final Logger log = LoggerFactory.getLogger(ExpoPushClient.class);
    private static final int MAX_MESSAGES_PER_REQUEST = 100;
    static final String ANDROID_CHANNEL_ID = "expiry-alerts";

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean enabled;
    private final String accessToken;

    public ExpoPushClient(@Value("${app.push.expo.base-url:https://exp.host}") String baseUrl,
                          @Value("${app.push.expo.access-token:}") String accessToken,
                          @Value("${app.push.enabled:true}") boolean enabled) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.accessToken = accessToken;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sends one message to every token. Returns the tokens Expo reported as no longer registered,
     * so the caller can forget them. Network or server errors are logged, never thrown.
     */
    public List<String> send(List<String> tokens, String title, String body, Map<String, Object> data) {
        List<String> unregistered = new ArrayList<>();
        if (!enabled || tokens.isEmpty()) {
            return unregistered;
        }
        for (int from = 0; from < tokens.size(); from += MAX_MESSAGES_PER_REQUEST) {
            List<String> chunk = tokens.subList(from, Math.min(from + MAX_MESSAGES_PER_REQUEST, tokens.size()));
            unregistered.addAll(sendChunk(chunk, title, body, data));
        }
        return unregistered;
    }

    private List<String> sendChunk(List<String> tokens, String title, String body, Map<String, Object> data) {
        List<Map<String, Object>> messages = tokens.stream()
                .map(token -> {
                    Map<String, Object> message = new LinkedHashMap<>();
                    message.put("to", token);
                    message.put("title", title);
                    message.put("body", body);
                    message.put("sound", "default");
                    message.put("priority", "high");
                    message.put("channelId", ANDROID_CHANNEL_ID);
                    message.put("data", data);
                    return message;
                })
                .toList();

        List<String> unregistered = new ArrayList<>();
        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri("/--/api/v2/push/send")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);
            if (accessToken != null && !accessToken.isBlank()) {
                request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
            }
            String response = request.body(messages).retrieve().body(String.class);

            // Tickets come back in the same order as the messages
            JsonNode tickets = objectMapper.readTree(response == null ? "{}" : response).path("data");
            for (int i = 0; i < tickets.size() && i < tokens.size(); i++) {
                JsonNode ticket = tickets.get(i);
                if (!"error".equals(ticket.path("status").asText())) {
                    continue;
                }
                String error = ticket.path("details").path("error").asText("");
                if ("DeviceNotRegistered".equals(error)) {
                    unregistered.add(tokens.get(i));
                } else {
                    log.warn("Expo push rejected a message: {} {}", error, ticket.path("message").asText(""));
                }
            }
        } catch (Exception exception) {
            log.warn("Expo push request failed: {}", exception.getMessage());
        }
        return unregistered;
    }
}
