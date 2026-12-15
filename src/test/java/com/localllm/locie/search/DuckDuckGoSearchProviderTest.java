package com.localllm.locie.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class DuckDuckGoSearchProviderTest {

    @Test
    void readsTitlesLinksAndSnippetsAndUnwrapsRedirects() {
        String html = """
                <div class="result results_links">
                  <h2 class="result__title">
                    <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpage%3Fa%3D1&amp;rut=abc">Example <b>Page</b></a>
                  </h2>
                  <a class="result__snippet" href="x">A short <b>summary</b> &amp; more.</a>
                </div>
                <div class="result results_links">
                  <h2 class="result__title">
                    <a rel="nofollow" class="result__a" href="https://second.example.org/doc">Second</a>
                  </h2>
                  <a class="result__snippet">Second snippet</a>
                </div>
                """;

        List<SearchResult> results = DuckDuckGoSearchProvider.parse(html, 5);

        assertThat(results).hasSize(2);
        assertThat(results.get(0)).isEqualTo(
                new SearchResult("Example Page", "https://example.com/page?a=1", "A short summary & more."));
        assertThat(results.get(1).url()).isEqualTo("https://second.example.org/doc");
        assertThat(results.get(1).snippet()).isEqualTo("Second snippet");
    }

    @Test
    void stopsAtTheLimitAndSkipsNonHttpLinks() {
        String html = """
                <a class="result__a" href="javascript:void(0)">Bad</a>
                <a class="result__a" href="https://a.test">A</a>
                <a class="result__a" href="https://b.test">B</a>
                """;

        List<SearchResult> results = DuckDuckGoSearchProvider.parse(html, 1);

        assertThat(results).extracting(SearchResult::url).containsExactly("https://a.test");
    }

    @Test
    void aChallengePageWithNoResultsIsEmptyNotAnError() {
        assertThat(DuckDuckGoSearchProvider.parse("<html><body>captcha</body></html>", 5)).isEmpty();
        assertThat(DuckDuckGoSearchProvider.parse(null, 5)).isEmpty();
    }
}
