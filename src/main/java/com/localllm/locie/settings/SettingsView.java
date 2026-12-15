package com.localllm.locie.settings;

/** Preferences as the UI sees them. */
public record SettingsView(
        Theme theme,
        String defaultModel,
        String systemPrompt,
        boolean documentsEnabled,
        boolean webSearchEnabled,
        boolean toolsEnabled) {

    static SettingsView from(UserSettings settings) {
        return new SettingsView(
                settings.getTheme(),
                settings.getDefaultModel(),
                settings.getSystemPrompt(),
                settings.isDocumentsEnabled(),
                settings.isWebSearchEnabled(),
                settings.isToolsEnabled());
    }
}
