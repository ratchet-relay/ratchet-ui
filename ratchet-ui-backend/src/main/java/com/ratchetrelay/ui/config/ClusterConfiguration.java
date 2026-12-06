package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.service.ClientCredentialService;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.service.impl.ClusterServiceImpl;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cluster entries. */
@Configuration(proxyBeanMethods = false)
public class ClusterConfiguration {

    @Bean
    ClusterService clusters(
            Database database,
            ClusterRepository clusters,
            UserCertRepository certificateRows,
            UserCertificateService certificates,
            CertificateUploadService uploads,
            ClientCredentialService credentials,
            ClientFactory factory,
            ClientPool pool,
            RightsService rights,
            UnlockMethodService unlockMethods,
            IssuerService issuers,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        return new ClusterServiceImpl(
                database,
                clusters,
                certificateRows,
                certificates,
                uploads,
                credentials,
                factory,
                pool,
                rights,
                unlockMethods,
                issuers,
                audit,
                clock,
                events);
    }
}
