package com.localllm.locie.search;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Keyless search through DuckDuckGo's HTML endpoint. The parser works on the result markup and
 * unwraps DuckDuckGo's redirect links; anything it cannot read is skipped, not guessed.
 */
@Component
public class DuckDuckGoSearchProvider implements WebSearchProvider {

    private static final String ENDPOINT = "https://html.duckduckgo.com/html/?q=";
    private static final String BROWSER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";
    private static final Pattern RESULT_ANCHOR = Pattern.compile(
            "(?s)<a\\b([^>]*\\bresult__a\\b[^>]*)>(.*?)</a>");
    private static final Pattern SNIPPET = Pattern.compile(
            "(?s)<(?:a|div)\\b[^>]*\\bresult__snippet\\b[^>]*>(.*?)</(?:a|div)>");
    private static final Pattern HREF = Pattern.compile("href=\"([^\"]+)\"");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern UDDG = Pattern.compile("uddg=([^&]+)");

    private final HttpClient client;
    private final Duration timeout;

    public DuckDuckGoSearchProvider(@Value("${locie.search.timeout:10s}") Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String id() {
        return "duckduckgo";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public List<SearchResult> search(String query, int limit) {
        URI uri = URI.create(ENDPOINT + URLEncoder.encode(query, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("User-Agent", BROWSER_AGENT)
                .header("Accept", "text/html")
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

    /** Package-private for tests: reads result titles, links and snippets from the HTML page. */
    static List<SearchResult> parse(String html, int limit) {
        List<SearchResult> results = new ArrayList<>();
        if (html == null || limit <= 0) {
            return results;
        }
        List<String> snippets = new ArrayList<>();
        Matcher snippetMatcher = SNIPPET.matcher(html);
        while (snippetMatcher.find()) {
            snippets.add(clean(snippetMatcher.group(1)));
        }

        Matcher matcher = RESULT_ANCHOR.matcher(html);
        int index = 0;
        while (matcher.find() && results.size() < limit) {
            String attributes = matcher.group(1);
            String title = clean(matcher.group(2));
            Matcher href = HREF.matcher(attributes);
            if (title.isEmpty() || !href.find()) {
                continue;
            }
            String url = resolveUrl(decodeEntities(href.group(1)));
            if (url == null) {
                continue;
            }
            String snippet = index < snippets.size() ? snippets.get(index) : "";
            results.add(new SearchResult(title, url, snippet));
            index++;
        }
        return results;
    }

    /** Turns DuckDuckGo's {@code //duckduckgo.com/l/?uddg=...} redirect into the real link. */
    private static String resolveUrl(String href) {
        String url = href.startsWith("//") ? "https:" + href : href;
        Matcher uddg = UDDG.matcher(url);
        if (uddg.find()) {
            try {
                url = URLDecoder.decode(uddg.group(1), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        return url.startsWith("http://") || url.startsWith("https://") ? url : null;
    }

    private static String clean(String html) {
        String text = TAG.matcher(html).replaceAll(" ");
        return decodeEntities(text).replaceAll("\\s+", " ").strip();
    }

    private static String decodeEntities(String text) {
        return text
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#x27;", "'")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ");
    }
}
