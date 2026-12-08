package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.TlsCertificate;
import com.ratchetrelay.ui.support.ApiNames;
import java.time.Instant;
import java.util.List;

/**
 * A TLS certificate: its subject and issuer (RFC 2253), {@code names} (its DNS and IP names),
 * whether self-signed, its validity, and {@code warnings}: {@code selfSigned}, {@code
 * privateIssuer} (its chain reaches no public CA: passkeys work only where browsers trust its
 * issuer), {@code expiresSoon} (within 30 days). Never its key.
 */
public record TlsCertificateResponse(
    String subject,
    List<String> names,
    String issuer,
    boolean selfSigned,
    Instant notBefore,
    Instant notAfter,
    List<String> warnings) {

  public static TlsCertificateResponse of(TlsCertificate c) {
    List<String> warnings = c.warnings().stream().map(ApiNames::of).toList();
    return new TlsCertificateResponse(
        c.subject(), c.names(), c.issuer(), c.selfSigned(), c.notBefore(), c.notAfter(), warnings);
  }
}
