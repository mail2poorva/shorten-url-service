package com.example.urlshortener.service;

import com.example.urlshortener.entity.UrlMapping;
import com.example.urlshortener.repository.UrlMappingRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class UrlService {

    public static final String URL_CACHE = "urlCache";

    private final UrlMappingRepository repository;
    private final Base62Encoder base62Encoder;

    public UrlService(UrlMappingRepository repository,
                      Base62Encoder base62Encoder) {
        this.repository = repository;
        this.base62Encoder = base62Encoder;
    }

    @Transactional
    public UrlMapping create(String longUrl, @Nullable String customAlias, @Nullable Instant expiresAt) {
        return create(longUrl, customAlias, expiresAt, null);
    }

    @Transactional
    public UrlMapping create(String longUrl, @Nullable String customAlias, @Nullable Instant expiresAt,
                             @Nullable Long ttlSeconds) {
        Instant effectiveExpiresAt = resolveExpiry(expiresAt, ttlSeconds);
        return (customAlias != null && !customAlias.isBlank())
                ? createWithAlias(longUrl, customAlias, effectiveExpiresAt)
                : createGenerated(longUrl, effectiveExpiresAt);
    }

    private UrlMapping createWithAlias(String longUrl, String alias, @Nullable Instant expiresAt) {
        try {
            // No check-then-insert: we rely on the UNIQUE constraint to serialize
            // concurrent requests for the same alias. Exactly one wins.
            return repository.saveAndFlush(new UrlMapping(longUrl, alias, expiresAt));
        } catch (DataIntegrityViolationException e) {
            throw new RuntimeException("Custom alias already in use: " + alias);
        }
    }

    private UrlMapping createGenerated(String longUrl, @Nullable Instant expiresAt) {
        // Two-phase save: persist with a temporary unique placeholder to obtain the
        // sequence-backed id, then derive a collision-free base62 code from that id.
        UrlMapping mapping = new UrlMapping(longUrl, "tmp-" + UUID.randomUUID(), expiresAt);
        mapping = repository.saveAndFlush(mapping);
        mapping.setShortCode(base62Encoder.encode(mapping.getId()));
        return repository.saveAndFlush(mapping);
    }

    private Instant resolveExpiry(@Nullable Instant expiresAt, @Nullable Long ttlSeconds) {
        if (expiresAt != null) {
            return expiresAt;
        }
        if (ttlSeconds != null && ttlSeconds > 0) {
            return Instant.now().plusSeconds(ttlSeconds);
        }
        return null;
    }

    @Cacheable(cacheNames = URL_CACHE, key = "#shortCode")
    @Transactional(readOnly = true)
    public CachedTarget resolve(String shortCode) {
        UrlMapping mapping = repository.findByShortCode(shortCode)
                .orElseThrow(() -> new RuntimeException("No URL found for code: " + shortCode));
        return new CachedTarget(mapping.getLongUrl(), mapping.getExpiresAt());
    }

    @Transactional
    public void recordAccess(String shortCode) {
        repository.incrementAccessCount(shortCode);
    }

    @CacheEvict(cacheNames = URL_CACHE, key = "#shortCode")
    public void evict(String shortCode) {
        // Cache entry removed via annotation.
    }

    @Transactional(readOnly = true)
    public UrlMapping getMetadata(String shortCode) {
        return repository.findByShortCode(shortCode)
                .orElseThrow(() -> new RuntimeException("No URL found for code: " + shortCode));
    }
}
