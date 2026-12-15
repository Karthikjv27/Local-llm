package com.localllm.locie.settings;

/** Partial update: a null field keeps its current value. */
public record UpdateSettingsRequest(
        Theme theme,
        String defaultModel,
        String systemPrompt,
        Boolean documentsEnabled,
        Boolean webSearchEnabled,
        Boolean toolsEnabled) {
}
