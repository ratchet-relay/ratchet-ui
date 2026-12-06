package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.ClusterCallsImpl;
import com.ratchetrelay.ui.config.impl.ClusterWritesImpl;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.impl.AclRepositoryImpl;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.PendingService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserAdminService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.service.impl.AdminRecheckServiceImpl;
import com.ratchetrelay.ui.service.impl.PendingServiceImpl;
import com.ratchetrelay.ui.service.impl.RightsServiceImpl;
import com.ratchetrelay.ui.service.impl.UiAdminServiceImpl;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Users' rights on clusters, and the pending indicator. */
@Configuration(proxyBeanMethods = false)
public class RightsConfiguration {

    /**
     * Also a session listener (Spring Boot registers it with the servlet container). A refresh
     * after a denial is waited for 5 s.
     */
    @Bean(destroyMethod = "close")
    RightsServiceImpl rightsService(
            ClusterRepository clusters,
            UserCertificateService certificates,
            ClusterConnections connections,
            Clock clock,
            AccessSettingService settings,
            AclRepository acls) {
        return new RightsServiceImpl(
                clusters, certificates, connections, clock, settings, acls, Duration.ofSeconds(5));
    }

    /** ACL reads through the SDK (tests put a fake in its place). */
    @Bean
    AclRepository aclGateway() {
        return new AclRepositoryImpl();
    }

    /** Cluster calls: the mapping of the SDK's exceptions and the refresh after a denial. */
    @Bean
    ClusterWrites clusterWrites(
            ClusterCalls calls, AuditService audit, UserCertRepository certificates) {
        return new ClusterWritesImpl(calls, audit, certificates);
    }

    @Bean
    ClusterCalls clusterCalls(ClusterConnections connections, RightsService rights) {
        return new ClusterCallsImpl(connections, rights);
    }

    /** The real check of UI admins (it replaced the U2 placeholder that named nobody). */
    @Bean
    UiAdminServiceImpl uiAdmins(
            Database database,
            UserCertRepository certificates,
            AccessSettingService settings,
            Clock clock) {
        return new UiAdminServiceImpl(database, certificates, settings, clock);
    }

    /** Runs at every unlock; the unlock waits for it 10 s at most. */
    @Bean(destroyMethod = "close")
    AdminRecheckServiceImpl adminRecheck(
            UserCertificateService certificates, RightsService rights, Clock clock) {
        return new AdminRecheckServiceImpl(certificates, rights, clock, Duration.ofSeconds(10));
    }

    /** The pending indicator ({@code GET /api/pending}). */
    @Bean
    PendingService pendingService(
            UserAdminService users,
            UserCertRepository certificates,
            ClusterRepository clusters,
            RightsService rights,
            AccessSettingService settings,
            Clock clock) {
        return new PendingServiceImpl(users, certificates, clusters, rights, settings, clock);
    }
}
