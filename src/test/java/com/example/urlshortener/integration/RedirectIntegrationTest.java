package com.example.urlshortener.integration;

import com.example.urlshortener.dto.CreateUrlRequest;
import com.example.urlshortener.dto.UrlResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.io.IOException;
import java.net.HttpURLConnection;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RedirectIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private TestRestTemplate nonRedirectingClient() {
        // Disable automatic redirect following so we can assert the 307 + Location directly.
        TestRestTemplate client = new TestRestTemplate();
        client.getRestTemplate().setRequestFactory(new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        });
        return client;
    }

    private String base() {
        return "http://localhost:" + port;
    }

    @Test
    void createThenRedirectReturns307WithLocation() {
        CreateUrlRequest request = new CreateUrlRequest();
        request.setLongUrl("https://example.com/landing");

        UrlResponse created = restTemplate.postForObject(base() + "/api/v1/urls", request, UrlResponse.class);
        assertThat(created).isNotNull();
        assertThat(created.shortCode()).isNotBlank();

        ResponseEntity<Void> redirect = nonRedirectingClient()
                .getForEntity(base() + "/" + created.shortCode(), Void.class);

        assertThat(redirect.getStatusCode()).isEqualTo(HttpStatus.TEMPORARY_REDIRECT);
        assertThat(redirect.getHeaders().getLocation()).isNotNull();
        assertThat(redirect.getHeaders().getLocation().toString()).isEqualTo("https://example.com/landing");
    }

    @Test
    void redirectIncrementsAccessCount() {
        CreateUrlRequest request = new CreateUrlRequest();
        request.setLongUrl("https://example.com/counted");
        request.setCustomAlias("hit-count");

        restTemplate.postForObject(base() + "/api/v1/urls", request, UrlResponse.class);

        TestRestTemplate client = nonRedirectingClient();
        client.getForEntity(base() + "/hit-count", Void.class);
        client.getForEntity(base() + "/hit-count", Void.class);
        client.getForEntity(base() + "/hit-count", Void.class);

        UrlResponse meta = restTemplate.getForObject(base() + "/api/v1/urls/hit-count", UrlResponse.class);
        assertThat(meta).isNotNull();
        assertThat(meta.accessCount()).isEqualTo(3L);
    }

    @Test
    void unknownCodeReturns404() {
        ResponseEntity<String> response = nonRedirectingClient()
                .getForEntity(base() + "/nope-not-here", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void duplicateAliasReturns409() {
        CreateUrlRequest first = new CreateUrlRequest();
        first.setLongUrl("https://example.com/a");
        first.setCustomAlias("conflict-me");
        ResponseEntity<UrlResponse> firstResponse =
                restTemplate.postForEntity(base() + "/api/v1/urls", first, UrlResponse.class);
        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        CreateUrlRequest second = new CreateUrlRequest();
        second.setLongUrl("https://example.com/b");
        second.setCustomAlias("conflict-me");
        ResponseEntity<String> secondResponse =
                restTemplate.postForEntity(base() + "/api/v1/urls", second, String.class);
        assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }
}
