package com.localllm.locie.search;

/** Which search engine is active, for the Settings screen. */
public record SearchStatus(String provider, boolean available) {
}
