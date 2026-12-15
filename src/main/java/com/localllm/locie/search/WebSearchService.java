package com.localllm.locie.search;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Picks the configured provider and turns results into prompt text.
 *
 * <p>A search failure never breaks a reply: {@link #contextFor(String)} returns empty and the
 * model answers without web results.
 */
@Slf4j
@Service
public class WebSearchService {

    private static final int SNIPPET_LIMIT = 500;
    private static final int TITLE_LIMIT = 160;

    private final List<WebSearchProvider> providers;
    private final String configured;
    private final int results;

    public WebSearchService(List<WebSearchProvider> providers,
                            @Value("${locie.search.provider:auto}") String configured,
                            @Value("${locie.search.results:5}") int results) {
        this.providers = providers;
        this.configured = configured == null ? "auto" : configured.strip().toLowerCase();
        this.results = Math.max(1, Math.min(results, 10));
    }

    public SearchStatus status() {
        WebSearchProvider active = active();
        return new SearchStatus(active == null ? "none" : active.id(), active != null);
    }

    /** Runs the search or throws {@link IllegalStateException}; used by the explicit search API. */
    public List<SearchResult> search(String query) {
        WebSearchProvider provider = active();
        if (provider == null) {
            throw new IllegalStateException("No web search provider is configured");
        }
        return provider.search(query, results);
    }

    /** Prompt block for a question, or empty when search is unavailable or fails. */
    public Optional<WebSearchContext> contextFor(String question) {
        if (question == null || question.isBlank()) {
            return Optional.empty();
        }
        try {
            List<SearchResult> found = search(question);
            if (found.isEmpty()) {
                return Optional.empty();
            }
            StringBuilder block = new StringBuilder("""
                    Web search results for the user's question. Use them when they answer the question, \
                    cite the source URL in square brackets, and say so plainly when they do not.
                    """);
            for (int i = 0; i < found.size(); i++) {
                SearchResult result = found.get(i);
                block.append('\n').append('[').append(i + 1).append("] ")
                        .append(limit(result.title(), TITLE_LIMIT)).append('\n')
                        .append(result.url()).append('\n')
                        .append(limit(result.snippet(), SNIPPET_LIMIT)).append('\n');
            }
            return Optional.of(new WebSearchContext(block.toString(), found));
        } catch (RuntimeException ex) {
            log.warn("web search skipped: {}", ex.toString());
            return Optional.empty();
        }
    }

    private WebSearchProvider active() {
        if (!"auto".equals(configured)) {
            return providers.stream()
                    .filter(provider -> provider.id().equals(configured))
                    .filter(WebSearchProvider::available)
                    .findFirst()
                    .orElse(null);
        }
        // Auto: a keyed provider wins; otherwise the keyless default.
        return providers.stream()
                .filter(WebSearchProvider::available)
                .min(Comparator.comparingInt(provider -> "brave".equals(provider.id()) ? 0 : 1))
                .orElse(null);
    }

    private static String limit(String text, int max) {
        if (text == null) {
            return "";
        }
        String compact = text.replaceAll("\\s+", " ").strip();
        return compact.length() <= max ? compact : compact.substring(0, max) + "…";
    }
}
