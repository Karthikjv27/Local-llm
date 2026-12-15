package com.localllm.locie.chat;

/** A downloadable transcript, already rendered in the requested format. */
public record ChatExport(String filename, String body) {
}
