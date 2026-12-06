package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.support.Pem;
import java.io.IOException;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder;

/**
 * Makes what an {@link IssuerKey} signs: the certificate request the operator signs as an
 * intermediate CA (u5.md section 2.1). Session certificates come with U5b.
 */
public final class CertificateMinter {

    /** The subject's CN; informative only, {@code rr_certgen intermediate} sets its own. */
    public static final String SUBJECT_CN = "Ratchet UI issuer";

    /** The longest organization name in a subject (the X.520 upper bound). */
    private static final int MAX_ORGANIZATION = 64;

    /**
     * The certificate request of an issuer key: subject {@code CN=Ratchet UI issuer, O=<cluster
     * name>}, nothing else requested (the operator's tool sets the extensions), signed by the key.
     *
     * @param key the issuer key
     * @param clusterName the cluster's name
     * @return the request, PEM
     */
    public String csr(IssuerKey key, String clusterName) {
        String organization =
                clusterName.length() > MAX_ORGANIZATION
                        ? clusterName.substring(0, MAX_ORGANIZATION)
                        : clusterName;
        X500Name subject =
                new X500NameBuilder(BCStyle.INSTANCE)
                        .addRDN(BCStyle.O, organization)
                        .addRDN(BCStyle.CN, SUBJECT_CN)
                        .build();
        PKCS10CertificationRequest request =
                new JcaPKCS10CertificationRequestBuilder(subject, key.publicKey())
                        .build(key.signer());

        try {
            return Pem.encode("CERTIFICATE REQUEST", request.getEncoded());
        } catch (IOException e) {
            throw new CryptoException("cannot encode the certificate request", e);
        }
    }
}
