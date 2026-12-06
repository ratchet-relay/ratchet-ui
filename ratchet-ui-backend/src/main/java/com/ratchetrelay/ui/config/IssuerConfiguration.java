package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.IssuerKeySeal;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.BannerService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.impl.BannerServiceImpl;
import com.ratchetrelay.ui.service.impl.IssuerServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The issuers of clusters in mode {@code issued} (D), and the banners. */
@Configuration(proxyBeanMethods = false)
public class IssuerConfiguration {

    @Bean
    IssuerKeySeal issuerKeySeal(Keyring keyring) {
        return new IssuerKeySeal(keyring);
    }

    @Bean
    CertificateMinter certificateMinter(Clock clock, SecureRandom random) {
        return new CertificateMinter(clock, random);
    }

    @Bean
    IssuerService issuerService(
            Database database,
            ClusterRepository clusters,
            IssuerRepository issuers,
            UserCertRepository certificates,
            IssuerKeySeal seal,
            CertificateMinter minter,
            RightsService rights,
            AccessSettingService settings,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            ApplicationEventPublisher events) {
        return new IssuerServiceImpl(
                database,
                clusters,
                issuers,
                certificates,
                seal,
                minter,
                rights,
                settings,
                audit,
                clock,
                random,
                events);
    }

    /** The banners ({@code GET /api/banners}). */
    @Bean
    BannerService bannerService(
            IssuerRepository issuers,
            ClusterRepository clusters,
            UserCertRepository certificates,
            AccessSettingService settings,
            Clock clock) {
        return new BannerServiceImpl(issuers, clusters, certificates, settings, clock);
    }
}
