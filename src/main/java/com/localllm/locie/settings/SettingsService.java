package com.localllm.locie.settings;

import com.localllm.locie.auth.CurrentUser;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and patches the signed-in account's preferences; missing rows are created on first use. */
@Service
public class SettingsService {

    private final UserSettingsRepository settings;
    private final CurrentUser currentUser;

    public SettingsService(UserSettingsRepository settings, CurrentUser currentUser) {
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @Transactional
    public SettingsView view() {
        return SettingsView.from(requireSettings());
    }

    @Transactional
    public SettingsView update(UpdateSettingsRequest request) {
        UserSettings entity = requireSettings();
        if (request.theme() != null) {
            entity.setTheme(request.theme());
        }
        if (request.defaultModel() != null) {
            entity.setDefaultModel(blankToNull(request.defaultModel()));
        }
        if (request.systemPrompt() != null) {
            entity.setSystemPrompt(blankToNull(request.systemPrompt()));
        }
        if (request.documentsEnabled() != null) {
            entity.setDocumentsEnabled(request.documentsEnabled());
        }
        if (request.webSearchEnabled() != null) {
            entity.setWebSearchEnabled(request.webSearchEnabled());
        }
        if (request.toolsEnabled() != null) {
            entity.setToolsEnabled(request.toolsEnabled());
        }
        entity.setUpdatedAt(Instant.now());
        return SettingsView.from(settings.saveAndFlush(entity));
    }

    private UserSettings requireSettings() {
        UUID userId = currentUser.id();
        return settings.findById(userId).orElseGet(() -> {
            UserSettings fresh = new UserSettings();
            fresh.setUserId(userId);
            fresh.setUpdatedAt(Instant.now());
            return settings.saveAndFlush(fresh);
        });
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
