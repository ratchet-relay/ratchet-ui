package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.Environment;
import org.jspecify.annotations.Nullable;

/**
 * What the operator's config file and environment give this app, read-only: the config file's path,
 * the public URL, the port, whether it serves HTTPS, the certificate served (null on plain HTTP;
 * its warnings include {@code notInCertificate} when the public URL's host is not among its names),
 * the database (null while it cannot be opened) and the master key's id (null when the key given
 * cannot be used). Never a secret.
 */
public record EnvironmentResponse(
    String configFile,
    String publicUrl,
    int port,
    boolean https,
    @Nullable TlsCertificateResponse certificate,
    @Nullable DatabaseServerResponse database,
    @Nullable String masterKeyId) {

  public static EnvironmentResponse of(Environment e) {
    return new EnvironmentResponse(
        e.configFile(),
        e.publicUrl().value(),
        e.port(),
        e.https(),
        e.certificate().map(TlsCertificateResponse::of).orElse(null),
        e.database().map(DatabaseServerResponse::of).orElse(null),
        e.masterKeyId().orElse(null));
  }
}
