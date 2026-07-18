package com.example.urlshortener.service;

import com.example.urlshortener.entity.UrlMapping;
import com.example.urlshortener.repository.UrlMappingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class UrlServiceTest {

    @Autowired
    private UrlService urlService;

    @Autowired
    private UrlMappingRepository repository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void reset() {
        repository.deleteAll();
        var cache = cacheManager.getCache(UrlService.URL_CACHE);
        if (cache != null) {
            cache.clear();
        }
    }

    @Test
    void createGeneratedProducesBase62Code() {
        UrlMapping mapping = urlService.create("https://example.com/page", null, null);

        assertThat(mapping.getShortCode()).matches("[0-9A-Za-z]+");
        assertThat(mapping.getShortCode()).doesNotStartWith("tmp-");
        assertThat(mapping.getLongUrl()).isEqualTo("https://example.com/page");
    }

    @Test
    void createWithAliasUsesProvidedAlias() {
        UrlMapping mapping = urlService.create("https://example.com", "my-alias", null);
        assertThat(mapping.getShortCode()).isEqualTo("my-alias");
    }

    @Test
    void duplicateAliasThrowsConflict() {
        urlService.create("https://example.com/first", "dup", null);

        assertThatThrownBy(() -> urlService.create("https://example.com/second", "dup", null))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Custom alias already in use");
    }

    @Test
    void resolveReturnsTargetAndPopulatesCache() {
        urlService.create("https://example.com/cached", "cache-me", null);

        CachedTarget target = urlService.resolve("cache-me");
        assertThat(target.longUrl()).isEqualTo("https://example.com/cached");

        var cache = cacheManager.getCache(UrlService.URL_CACHE);
        assertThat(cache).isNotNull();
        assertThat(cache.get("cache-me")).isNotNull();
    }

    @Test
    void recordAccessIncrementsCountAtomically() {
        urlService.create("https://example.com", "counted", null);

        urlService.recordAccess("counted");
        urlService.recordAccess("counted");

        assertThat(urlService.getMetadata("counted").getAccessCount()).isEqualTo(2L);
    }

    @Test
    void createWithTtlComputesExpiryTimestamp() {
        Instant before = Instant.now();
        UrlMapping mapping = urlService.create("https://example.com/ttl", "ttl-alias", null, 2L);
        Instant after = Instant.now();

        assertThat(mapping.getExpiresAt()).isNotNull();
        assertThat(mapping.getExpiresAt()).isAfter(before);
        assertThat(mapping.getExpiresAt()).isBefore(after.plusSeconds(5));
    }

    @Test
    void resolveUnknownThrowsNotFound() {
        assertThatThrownBy(() -> urlService.resolve("does-not-exist"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("No URL found for code");
    }
}
