package com.example.urlshortener.dto;

import com.example.urlshortener.entity.UrlMapping;

import java.time.Instant;

public record UrlResponse(
        String shortCode,
        String shortUrl,
        String longUrl,
        long accessCount,
        Instant createdAt,
        Instant expiresAt
) {
    public static UrlResponse from(UrlMapping mapping, String baseUrl) {
        String shortUrl = baseUrl.endsWith("/")
                ? baseUrl + mapping.getShortCode()
                : baseUrl + "/" + mapping.getShortCode();
        return new UrlResponse(
                mapping.getShortCode(),
                shortUrl,
                mapping.getLongUrl(),
                mapping.getAccessCount(),
                mapping.getCreatedAt(),
                mapping.getExpiresAt()
        );
    }
}
