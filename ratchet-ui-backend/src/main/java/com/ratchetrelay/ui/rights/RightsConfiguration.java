package com.ratchetrelay.ui.rights;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.cert.UserCertificates;
import com.ratchetrelay.ui.connect.AccessSettings;
import com.ratchetrelay.ui.connect.ClusterConnections;
import com.ratchetrelay.ui.store.ClusterRepository;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.UserCertRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Users' rights on clusters. */
@Configuration(proxyBeanMethods = false)
public class RightsConfiguration {

    /**
     * Also a session listener (Spring Boot registers it with the servlet container). A refresh
     * after a denial is waited for 5 s.
     */
    @Bean(destroyMethod = "close")
    DefaultRightsService rightsService(
            ClusterRepository clusters,
            UserCertificates certificates,
            ClusterConnections connections,
            Clock clock,
            AccessSettings settings,
            AclGateway acls) {
        return new DefaultRightsService(
                clusters, certificates, connections, clock, settings, acls, Duration.ofSeconds(5));
    }

    /** ACL reads through the SDK (tests put a fake in its place). */
    @Bean
    AclGateway aclGateway() {
        return new SdkAclGateway();
    }

    /** Cluster calls: the mapping of the SDK's exceptions and the refresh after a denial. */
    @Bean
    ClusterWrites clusterWrites(
            ClusterCalls calls, AuditLog audit, UserCertRepository certificates) {
        return new DefaultClusterWrites(calls, audit, certificates);
    }

    @Bean
    ClusterCalls clusterCalls(ClusterConnections connections, RightsService rights) {
        return new DefaultClusterCalls(connections, rights);
    }

    /** The real check of UI admins (it replaced the U2 placeholder that named nobody). */
    @Bean
    CertificateUiAdmins uiAdmins(
            Database database,
            UserCertRepository certificates,
            AccessSettings settings,
            Clock clock) {
        return new CertificateUiAdmins(database, certificates, settings, clock);
    }

    /** Runs at every unlock; the unlock waits for it 10 s at most. */
    @Bean(destroyMethod = "close")
    DefaultAdminRecheck adminRecheck(
            UserCertificates certificates, RightsService rights, Clock clock) {
        return new DefaultAdminRecheck(certificates, rights, clock, Duration.ofSeconds(10));
    }
}
