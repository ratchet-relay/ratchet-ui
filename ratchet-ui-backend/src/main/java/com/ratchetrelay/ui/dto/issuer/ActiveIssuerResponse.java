package com.ratchetrelay.ui.dto.issuer;

import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.Pem;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The active issuer: the public part of the signed intermediate.
 *
 * @param subject the intermediate's subject
 * @param fingerprintSha256 its SHA-256, hex
 * @param notBefore the start of its validity
 * @param notAfter its end
 * @param nameConstraint the trust domain it is limited to, null for none
 * @param anchor the CA it chains to
 * @param keyStore where its key is kept: {@code database} or {@code pkcs11}
 * @param keyRef its label on the PKCS#11 token; null in the database
 */
public record ActiveIssuerResponse(
    String subject,
    String fingerprintSha256,
    Instant notBefore,
    Instant notAfter,
    @Nullable String nameConstraint,
    IssuerAnchorResponse anchor,
    String keyStore,
    @Nullable String keyRef) {

  /**
   * @param i an active issuer
   * @return the response
   */
  public static ActiveIssuerResponse of(Issuer i) {
    X509Certificate intermediate = Pem.certificates(i.certificate().orElseThrow(), "issuer").get(0);
    List<X509Certificate> above = Pem.certificates(i.chain().orElseThrow(), "issuer chain");
    X509Certificate anchor = above.get(above.size() - 1);
    return new ActiveIssuerResponse(
        intermediate.getSubjectX500Principal().getName(),
        i.fingerprint().orElseThrow(),
        i.notBefore().orElseThrow(),
        i.notAfter().orElseThrow(),
        i.nameConstraint().orElse(null),
        new IssuerAnchorResponse(
            anchor.getSubjectX500Principal().getName(),
            CertificateUploadServiceImpl.fingerprint(anchor),
            anchor.getNotAfter().toInstant()),
        i.keyStore().id(),
        i.keyRef().orElse(null));
  }
}
