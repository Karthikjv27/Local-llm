package com.localllm.locie.search;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Brave Search API provider. Enabled only when {@code locie.search.brave-api-key} is set. */
@Component
public class BraveSearchProvider implements WebSearchProvider {

    private static final String ENDPOINT = "https://api.search.brave.com/res/v1/web/search?count=";

    private final ObjectMapper mapper;
    private final String apiKey;
    private final Duration timeout;
    private final HttpClient client;

    public BraveSearchProvider(ObjectMapper mapper,
                               @Value("${locie.search.brave-api-key:}") String apiKey,
                               @Value("${locie.search.timeout:10s}") Duration timeout) {
        this.mapper = mapper;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public String id() {
        return "brave";
    }

    @Override
    public boolean available() {
        return !apiKey.isEmpty();
    }

    @Override
    public List<SearchResult> search(String query, int limit) {
        if (!available()) {
            throw new IllegalStateException("Brave Search API key is not configured");
        }
        int count = Math.max(1, Math.min(limit, 10));
        URI uri = URI.create(ENDPOINT + count + "&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("X-Subscription-Token", apiKey)
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Web search failed: " + ex.getMessage(), ex);
        }
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Web search answered with " + response.statusCode());
        }
        return parse(response.body(), limit);
    }

    List<SearchResult> parse(String body, int limit) {
        List<SearchResult> results = new ArrayList<>();
        JsonNode root = mapper.readTree(body);
        for (JsonNode item : root.path("web").path("results")) {
            if (results.size() >= limit) {
                break;
            }
            String url = item.path("url").asText("");
            String title = item.path("title").asText("");
            if (url.isEmpty() || title.isEmpty()) {
                continue;
            }
            results.add(new SearchResult(title, url, item.path("description").asText("")));
        }
        return results;
    }
}
