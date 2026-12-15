package com.localllm.locie.search;

import java.util.List;

/**
 * Port for a web search backend. Adding another engine (SearXNG, Tavily, ...) means adding one
 * implementation; the chat code only sees {@link SearchResult}.
 */
public interface WebSearchProvider {

    /** Stable id used in the configuration and the status endpoint. */
    String id();

    /** False when this provider is missing configuration it needs (for example an API key). */
    boolean available();

    /** Best results first; returns an empty list when the web has no match. */
    List<SearchResult> search(String query, int limit);
}
