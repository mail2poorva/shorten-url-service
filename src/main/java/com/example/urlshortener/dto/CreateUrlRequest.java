package com.example.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class CreateUrlRequest {

    @NotBlank(message = "longUrl is required")
    @Size(max = 2048, message = "longUrl must be at most 2048 characters")
    private String longUrl;

    @Pattern(
            regexp = "^[A-Za-z0-9_-]{3,30}$",
            message = "customAlias must be 3-30 chars of letters, digits, '-' or '_'"
    )
    private String customAlias;

    // Optional absolute expiry instant (ISO-8601, e.g. 2030-01-01T00:00:00Z).
    private Instant expiresAt;

    // Optional TTL in seconds. If provided, the link expires automatically after this duration.
    @Positive(message = "ttlSeconds must be positive")
    private Long ttlSeconds;

    public String getLongUrl() {
        return longUrl;
    }

    public void setLongUrl(String longUrl) {
        this.longUrl = longUrl;
    }

    public String getCustomAlias() {
        return customAlias;
    }

    public void setCustomAlias(String customAlias) {
        this.customAlias = customAlias;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Long getTtlSeconds() {
        return ttlSeconds;
    }

    public void setTtlSeconds(Long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }
}
