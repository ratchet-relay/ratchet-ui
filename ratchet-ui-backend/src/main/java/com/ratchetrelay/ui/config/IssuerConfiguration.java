package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.IssuerKeySeal;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.Pkcs11Token;
import com.ratchetrelay.ui.repository.AdminLossRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.BannerService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.impl.BannerServiceImpl;
import com.ratchetrelay.ui.service.impl.IssuerServiceImpl;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The issuers of clusters in mode {@code issued} (D), the optional PKCS#11 token for their keys,
 * and the banners.
 */
@Configuration(proxyBeanMethods = false)
public class IssuerConfiguration {

  private static final String LIBRARY = "RATCHET_UI_ISSUER_PKCS11_LIBRARY";
  private static final String SLOT = "RATCHET_UI_ISSUER_PKCS11_SLOT";
  private static final String SLOT_LIST_INDEX = "RATCHET_UI_ISSUER_PKCS11_SLOT_LIST_INDEX";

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
      ApplicationEventPublisher events,
      RatchetUiConfiguration configuration) {
    Optional<Pkcs11Token> token = pkcs11Token(configuration.issuer().pkcs11());
    token.ifPresent(Pkcs11Token::check);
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
        events,
        token);
  }

  /**
   * The PKCS#11 token from {@code ratchet.ui.issuer.pkcs11.*}: none when no library is given.
   * Settings that cannot be right stop the start; a token that cannot be reached does not ({@link
   * Pkcs11Token#check()} logs it).
   *
   * @param p the properties
   * @return the token, if one is configured
   * @throws IllegalStateException a setting is not valid
   */
  static Optional<Pkcs11Token> pkcs11Token(RatchetUiConfiguration.Issuer.Pkcs11 p) {
    if (blank(p.library())) {
      return Optional.empty();
    }

    Path library = library(p.library().strip());

    if (blank(p.pin())) {
      throw cannotStart(Pkcs11Token.PIN_VARIABLE + " is needed with " + LIBRARY);
    }

    if (!blank(p.slot()) && !blank(p.slotListIndex())) {
      throw cannotStart("give " + SLOT + " or " + SLOT_LIST_INDEX + ", not both");
    }

    Long slot = blank(p.slot()) ? null : number(SLOT, p.slot());
    long index = blank(p.slotListIndex()) ? 0 : number(SLOT_LIST_INDEX, p.slotListIndex());

    if (index > Integer.MAX_VALUE) {
      throw cannotStart(SLOT_LIST_INDEX + " is too large: " + index);
    }

    return Optional.of(new Pkcs11Token(library, slot, (int) index, p.pin()));
  }

  private static Path library(String given) {
    Path library;

    try {
      library = Path.of(given);
    } catch (InvalidPathException e) {
      throw cannotStart(LIBRARY + " is not a path: " + given);
    }

    // The provider's configuration quotes the path: no quote may be in it.
    if (!library.isAbsolute() || given.contains("\"")) {
      throw cannotStart(LIBRARY + " must be an absolute path: " + given);
    }

    return library;
  }

  private static long number(String name, String given) {
    try {
      long n = Long.parseLong(given.strip());

      if (n >= 0) {
        return n;
      }
    } catch (NumberFormatException e) {
      // Said below.
    }

    throw cannotStart(name + " must be a number, 0 or more: " + given);
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static IllegalStateException cannotStart(String message) {
    return new IllegalStateException("Cannot start: " + message);
  }

  /** The banners ({@code GET /api/banners}), and the losses of UI admin they tell of. */
  @Bean
  BannerService bannerService(
      IssuerRepository issuers,
      ClusterRepository clusters,
      UserCertRepository certificates,
      AccessSettingService settings,
      RecoveryRepository runs,
      RecoveryService recovery,
      UserRepository users,
      AdminLossRepository losses,
      Clock clock) {
    return new BannerServiceImpl(
        issuers, clusters, certificates, settings, runs, recovery, users, losses, clock);
  }
}
