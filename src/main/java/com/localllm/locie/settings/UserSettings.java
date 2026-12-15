package com.localllm.locie.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One row per account: appearance, defaults for new chats, and feature switches. */
@Entity
@Table(name = "user_settings")
@Getter
@Setter
public class UserSettings {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "text")
    private Theme theme = Theme.SYSTEM;

    @Column(name = "default_model", columnDefinition = "text")
    private String defaultModel;

    @Column(name = "system_prompt", columnDefinition = "text")
    private String systemPrompt;

    @Column(name = "documents_enabled", nullable = false)
    private boolean documentsEnabled = true;

    @Column(name = "web_search_enabled", nullable = false)
    private boolean webSearchEnabled = false;

    @Column(name = "tools_enabled", nullable = false)
    private boolean toolsEnabled = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
