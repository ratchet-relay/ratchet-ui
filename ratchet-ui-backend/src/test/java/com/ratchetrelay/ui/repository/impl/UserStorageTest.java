package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The user and cluster tables on SQLite (the same checks run on PostgreSQL in {@link
 * PostgresSetupTest}).
 */
public class UserStorageTest {

    @TempDir Path temp;

    @Test
    void theUserTablesKeepTheirRules() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            assertFalse(ui.bean(UserRepository.class).any(), "no database yet");
            ui.setupThroughMasterKey();
            assertFalse(ui.bean(UserRepository.class).any());
            UserStorageChecks.run(ui.bean(UserRepository.class));
            EmailTokenChecks.run(
                    ui.bean(UserRepository.class), ui.bean(EmailTokenRepository.class));
            UnlockStorageChecks.run(
                    ui.bean(UserRepository.class), ui.bean(UnlockMethodRepository.class));
            ClusterStorageChecks.run(
                    ui.bean(UserRepository.class),
                    ui.bean(ClusterRepository.class),
                    ui.bean(UserCertRepository.class),
                    ui.bean(AuditService.class));
        }
    }
}
