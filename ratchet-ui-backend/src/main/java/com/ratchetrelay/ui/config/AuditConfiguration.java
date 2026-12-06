package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.job.AuditRetentionJob;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.impl.AuditRetentionServiceImpl;
import com.ratchetrelay.ui.service.impl.AuditServiceImpl;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The audit log, its retention and the daily delete. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class AuditConfiguration {

    @Bean
    AuditService auditLog(AuditRepository events, Clock clock) {
        return new AuditServiceImpl(events, clock);
    }

    @Bean
    AuditRetentionService auditRetention(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit,
            Clock clock) {
        return new AuditRetentionServiceImpl(ui, database, settings, audit, clock);
    }

    @Bean
    AuditRetentionJob auditRetentionSchedule(AuditRetentionService retention, SetupService setup) {
        return new AuditRetentionJob(retention, setup);
    }
}
