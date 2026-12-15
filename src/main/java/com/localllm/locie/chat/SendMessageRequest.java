package com.localllm.locie.chat;

import jakarta.validation.constraints.NotBlank;

/**
 * A user turn. {@code useDocuments}, {@code webSearch} and {@code useTools} are optional per turn
 * so the composer switches can change context without touching the stored chat.
 */
public record SendMessageRequest(@NotBlank String content, Boolean useDocuments, Boolean webSearch,
                                 Boolean useTools) {

    public boolean documents() {
        return useDocuments == null || useDocuments;
    }

    public boolean web() {
        return webSearch != null && webSearch;
    }

    public boolean tools() {
        return useTools != null && useTools;
    }
}
