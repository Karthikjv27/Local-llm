package com.localllm.locie.settings;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface UserSettingsRepository extends JpaRepository<UserSettings, UUID> {
}
