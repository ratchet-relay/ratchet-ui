package com.ratchetrelay.ui.model.certificate;

import com.ratchetrelay.ui.model.acl.Rights;
import java.util.Objects;

/**
 * An upload stored: the certificate as stored, the rights read with it, and whether it replaced
 * one.
 */
public final class StoredUpload {

    private final UserCertificate certificate;
    private final Rights rights;
    private final boolean replaced;

    /**
     * @param certificate the stored certificate
     * @param rights the rights read with it
     * @param replaced whether it replaced the user's earlier one
     */
    public StoredUpload(UserCertificate certificate, Rights rights, boolean replaced) {
        this.certificate = Objects.requireNonNull(certificate, "certificate");
        this.rights = Objects.requireNonNull(rights, "rights");
        this.replaced = replaced;
    }

    /**
     * @return the stored certificate
     */
    public UserCertificate certificate() {
        return certificate;
    }

    /**
     * @return the rights read with it
     */
    public Rights rights() {
        return rights;
    }

    /**
     * @return whether it replaced an earlier one
     */
    public boolean replaced() {
        return replaced;
    }

    @Override
    public String toString() {
        return "StoredUpload{" + certificate + (replaced ? ", replaced" : "") + "}";
    }
}
