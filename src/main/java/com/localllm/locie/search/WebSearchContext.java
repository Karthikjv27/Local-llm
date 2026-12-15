package com.localllm.locie.search;

import java.util.List;

/** The system block for one question and the results it was built from. */
public record WebSearchContext(String text, List<SearchResult> results) {
}
