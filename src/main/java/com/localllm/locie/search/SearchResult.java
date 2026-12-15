package com.localllm.locie.search;

/** One normalized web result, independent of the provider that returned it. */
public record SearchResult(String title, String url, String snippet) {
}
