package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.service.ClientCredentialService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.service.impl.ClientCredentialServiceImpl;
import com.ratchetrelay.ui.service.impl.UserCertificateServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Users' certificates for clusters. */
@Configuration(proxyBeanMethods = false)
public class CertificateConfiguration {

    @Bean
    CertificateUploadService certificateUploads(Clock clock, SecureRandom random) {
        return new CertificateUploadServiceImpl(clock, random);
    }

    @Bean
    PrivateKeySeal privateKeySeal(Keyring keyring, SecureRandom random) {
        return new PrivateKeySeal(keyring, random);
    }

    @Bean
    ClientCredentialService clientCredentials(
            ClusterRepository clusters,
            UserCertRepository certificates,
            IssuerRepository issuers,
            UnlockMethodService unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            SessionCertificates sessionCertificates,
            Clock clock) {
        return new ClientCredentialServiceImpl(
                clusters,
                certificates,
                issuers,
                unlockMethods,
                unlocked,
                seal,
                sessionCertificates,
                clock);
    }

    @Bean
    UserCertificateService userCertificates(
            Database database,
            UserCertRepository certificates,
            ClusterRepository clusters,
            CertificateUploadService uploads,
            ClientFactory factory,
            ClientPool pool,
            UnlockMethodService unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events,
            AclRepository acls) {
        return new UserCertificateServiceImpl(
                database,
                certificates,
                clusters,
                uploads,
                factory,
                pool,
                unlockMethods,
                unlocked,
                seal,
                audit,
                clock,
                events,
                acls);
    }
}
