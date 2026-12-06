package com.ratchetrelay.ui.audit;

import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The audit log, its retention and the daily delete. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class AuditConfiguration {

    @Bean
    AuditLog auditLog(Database database, Clock clock) {
        return new DatabaseAuditLog(database, clock);
    }

    @Bean
    AuditRetention auditRetention(
            Database database, SettingRepository settings, AuditLog audit, Clock clock) {
        return new StoredAuditRetention(database, settings, audit, clock);
    }

    @Bean
    AuditRetentionSchedule auditRetentionSchedule(AuditRetention retention, SetupService setup) {
        return new AuditRetentionSchedule(retention, setup);
    }
}
