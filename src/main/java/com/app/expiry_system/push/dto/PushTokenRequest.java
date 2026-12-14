package com.app.expiry_system.push.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class PushTokenRequest {

    @NotBlank(message = "token is required")
    @Size(max = 255, message = "token is too long")
    private String token;

    /** "ios" or "android"; informational only. */
    @Size(max = 20, message = "platform is too long")
    private String platform;

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
}
