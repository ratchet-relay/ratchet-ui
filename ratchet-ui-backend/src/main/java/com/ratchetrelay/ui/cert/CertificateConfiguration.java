package com.ratchetrelay.ui.cert;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.connect.ClientFactory;
import com.ratchetrelay.ui.connect.ClientKeys;
import com.ratchetrelay.ui.connect.ClientPool;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.store.ClusterRepository;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.UserCertRepository;
import com.ratchetrelay.ui.user.UnlockMethods;
import com.ratchetrelay.ui.user.UnlockedKeys;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Users' certificates for clusters. */
@Configuration(proxyBeanMethods = false)
public class CertificateConfiguration {

    @Bean
    CertificateUploads certificateUploads(Clock clock, SecureRandom random) {
        return new DefaultCertificateUploads(clock, random);
    }

    @Bean
    PrivateKeySeal privateKeySeal(Keyring keyring, SecureRandom random) {
        return new PrivateKeySeal(keyring, random);
    }

    @Bean
    ClientKeys clientKeys(
            UserCertRepository certificates,
            UnlockMethods unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            Clock clock) {
        return new StoredClientKeys(certificates, unlockMethods, unlocked, seal, clock);
    }

    @Bean
    UserCertificates userCertificates(
            Database database,
            UserCertRepository certificates,
            ClusterRepository clusters,
            CertificateUploads uploads,
            ClientFactory factory,
            ClientPool pool,
            UnlockMethods unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            AuditLog audit,
            Clock clock,
            ApplicationEventPublisher events,
            AclGateway acls) {
        return new DefaultUserCertificates(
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
