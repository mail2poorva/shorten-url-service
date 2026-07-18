package com.example.urlshortener.repository;

import com.example.urlshortener.entity.UrlMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UrlMappingRepository extends JpaRepository<UrlMapping, Long> {

    Optional<UrlMapping> findByShortCode(String shortCode);

    // Atomic, lost-update-safe increment. Executed directly by the DB so concurrent
    // redirects never clobber each other's counts (no read-modify-write in Java).
    @Modifying
    @Query("UPDATE UrlMapping u SET u.accessCount = u.accessCount + 1 WHERE u.shortCode = :shortCode")
    int incrementAccessCount(@Param("shortCode") String shortCode);
}
