package com.example.urlshortener.integration;

import com.example.urlshortener.dto.CreateUrlRequest;
import com.example.urlshortener.repository.UrlMappingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConcurrentAliasIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UrlMappingRepository repository;

    @Test
    void concurrentSameAliasProducesExactlyOneWinner() throws Exception {
        final int threads = 32;
        final String alias = "race-alias";
        final String url = "http://localhost:" + port + "/api/v1/urls";

        // Barrier makes all threads fire the POST as close to simultaneously as possible.
        CyclicBarrier barrier = new CyclicBarrier(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);

        AtomicInteger created = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();

        List<Callable<Void>> tasks = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            tasks.add(() -> {
                CreateUrlRequest request = new CreateUrlRequest();
                request.setLongUrl("https://example.com/target-" + idx);
                request.setCustomAlias(alias);

                barrier.await();
                ResponseEntity<String> response =
                        restTemplate.postForEntity(url, request, String.class);

                HttpStatus status = HttpStatus.valueOf(response.getStatusCode().value());
                if (status == HttpStatus.CREATED) {
                    created.incrementAndGet();
                } else if (status == HttpStatus.CONFLICT) {
                    conflicts.incrementAndGet();
                } else {
                    other.incrementAndGet();
                }
                return null;
            });
        }

        List<Future<Void>> futures = pool.invokeAll(tasks);
        for (Future<Void> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(created.get()).as("exactly one winner").isEqualTo(1);
        assertThat(conflicts.get()).as("all others conflict").isEqualTo(threads - 1);
        assertThat(other.get()).as("no unexpected statuses").isZero();

        assertThat(repository.findByShortCode(alias)).isPresent();
    }
}
