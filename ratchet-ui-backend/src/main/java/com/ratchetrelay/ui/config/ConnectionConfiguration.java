package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.ClientFactoryImpl;
import com.ratchetrelay.ui.config.impl.ClientPoolImpl;
import com.ratchetrelay.ui.config.impl.ClusterConnectionsImpl;
import com.ratchetrelay.ui.config.impl.EnrollmentChallengesImpl;
import com.ratchetrelay.ui.config.impl.SessionCertificatesImpl;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.job.ClientPoolSweepJob;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.ClientCredentialService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.impl.AccessSettingServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** The clients of signed-in sessions. */
@Configuration(proxyBeanMethods = false)
public class ConnectionConfiguration {

    @Bean
    ClientFactory clientFactory() {
        return new ClientFactoryImpl();
    }

    /** Every client closes at shutdown. */
    @Bean(destroyMethod = "closeAll")
    ClientPool clientPool(Clock clock) {
        return new ClientPoolImpl(clock);
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    ClientPoolListener clientPoolListener(ClientPool pool) {
        return new ClientPoolListener(pool);
    }

    /**
     * The sessions' certificates (mode {@code issued}). The issuer service is resolved lazily: it
     * reads rights through the cluster connections, which stand on these certificates.
     */
    @Bean
    SessionCertificates sessionCertificates(
            UserCertRepository enrollments,
            @Lazy IssuerService issuers,
            CertificateMinter minter,
            AccessSettingService settings,
            AuditService audit,
            Clock clock) {
        return new SessionCertificatesImpl(enrollments, issuers, minter, settings, audit, clock);
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    SessionCertificatesListener sessionCertificatesListener(
            SessionCertificates certificates, EnrollmentChallenges challenges) {
        return new SessionCertificatesListener(certificates, challenges);
    }

    /** The open enrollment challenges (mode {@code issued}). */
    @Bean
    EnrollmentChallenges enrollmentChallenges(Clock clock, SecureRandom random) {
        return new EnrollmentChallengesImpl(clock, random);
    }

    @Bean
    AccessSettingService accessSettings(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        return new AccessSettingServiceImpl(ui, database, settings, audit);
    }

    @Bean
    ClientPoolSweepJob clientPoolSweeper(ClientPool pool, AccessSettingService settings) {
        return new ClientPoolSweepJob(pool, settings);
    }

    @Bean
    ClusterConnections clusterConnections(
            ClusterRepository clusters,
            ClientCredentialService credentials,
            ClientFactory factory,
            ClientPool pool) {
        return new ClusterConnectionsImpl(clusters, credentials, factory, pool);
    }
}
