package com.example.urlshortener.service;

import java.time.Instant;

// Lightweight, immutable value cached on the redirect hot path.
// expiresAt never changes after creation, so caching it is safe.
public record CachedTarget(String longUrl, Instant expiresAt) {
}
