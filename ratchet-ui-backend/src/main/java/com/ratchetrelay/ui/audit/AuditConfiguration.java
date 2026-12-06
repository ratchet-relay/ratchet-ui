package com.ratchetrelay.ui.audit;

import com.ratchetrelay.ui.store.Database;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The audit log. */
@Configuration(proxyBeanMethods = false)
public class AuditConfiguration {

    @Bean
    AuditLog auditLog(Database database, Clock clock) {
        return new DatabaseAuditLog(database, clock);
    }
}
