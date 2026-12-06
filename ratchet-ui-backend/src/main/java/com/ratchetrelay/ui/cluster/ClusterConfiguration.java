package com.ratchetrelay.ui.cluster;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.cert.CertificateUploads;
import com.ratchetrelay.ui.cert.UserCertificates;
import com.ratchetrelay.ui.connect.ClientFactory;
import com.ratchetrelay.ui.connect.ClientKeys;
import com.ratchetrelay.ui.connect.ClientPool;
import com.ratchetrelay.ui.rights.RightsService;
import com.ratchetrelay.ui.store.ClusterRepository;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.UserCertRepository;
import com.ratchetrelay.ui.user.UnlockMethods;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cluster entries. */
@Configuration(proxyBeanMethods = false)
public class ClusterConfiguration {

    @Bean
    Clusters clusters(
            Database database,
            ClusterRepository clusters,
            UserCertRepository certificateRows,
            UserCertificates certificates,
            CertificateUploads uploads,
            ClientKeys keys,
            ClientFactory factory,
            ClientPool pool,
            RightsService rights,
            UnlockMethods unlockMethods,
            AuditLog audit,
            Clock clock,
            ApplicationEventPublisher events) {
        return new DefaultClusters(
                database,
                clusters,
                certificateRows,
                certificates,
                uploads,
                keys,
                factory,
                pool,
                rights,
                unlockMethods,
                audit,
                clock,
                events);
    }
}
