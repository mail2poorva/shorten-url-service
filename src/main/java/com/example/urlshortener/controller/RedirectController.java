package com.example.urlshortener.controller;

import com.example.urlshortener.service.CachedTarget;
import com.example.urlshortener.service.UrlService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Instant;

@RestController
public class RedirectController {

    private final UrlService urlService;

    public RedirectController(UrlService urlService) {
        this.urlService = urlService;
    }

    // Single-segment path. Spring matches the more specific /api/v1/** mappings first,
    // so this only handles bare short codes like GET /abc123.
    @GetMapping("/{shortCode:[A-Za-z0-9_-]+}")
    public ResponseEntity<Void> redirect(@PathVariable String shortCode) {
        CachedTarget target = urlService.resolve(shortCode); // cache-first; throws 404 if unknown

        if (target.expiresAt() != null && Instant.now().isAfter(target.expiresAt())) {
            urlService.evict(shortCode);
            throw new RuntimeException("Short URL has expired: " + shortCode);
        }

        urlService.recordAccess(shortCode);

        return ResponseEntity
                .status(HttpStatus.TEMPORARY_REDIRECT)
                .location(URI.create(target.longUrl()))
                .build();
    }
}
