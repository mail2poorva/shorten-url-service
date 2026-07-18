package com.example.urlshortener.controller;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HomeController {

    // Friendly landing page so hitting the base URL in a browser doesn't show a bare 404.
    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public String home() {
        return """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>URL Shortener</title>
                  <style>
                    body { font-family: system-ui, sans-serif; max-width: 640px; margin: 3rem auto; padding: 0 1rem; color: #1a1a1a; }
                    code, pre { background: #f4f4f5; border-radius: 6px; }
                    code { padding: 2px 6px; }
                    pre { padding: 12px; overflow-x: auto; }
                    h1 { margin-bottom: .25rem; }
                    .muted { color: #666; }
                  </style>
                </head>
                <body>
                  <h1>URL Shortener</h1>
                  <p class="muted">Service is up and running.</p>
                  <h3>Create a short URL</h3>
                  <pre>curl -X POST /api/v1/urls \\
                     -H 'Content-Type: application/json' \\
                     -d '{"longUrl":"https://example.com"}'</pre>
                  <h3>Use it</h3>
                  <ul>
                    <li>Redirect: <code>GET /{shortCode}</code></li>
                    <li>Metadata: <code>GET /api/v1/urls/{shortCode}</code></li>
                    <li>Health: <code>GET /actuator/health</code></li>
                  </ul>
                </body>
                </html>
                """;
    }
}
