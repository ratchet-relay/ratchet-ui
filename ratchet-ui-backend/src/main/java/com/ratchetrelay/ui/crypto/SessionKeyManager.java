package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import java.net.Socket;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedKeyManager;

/**
 * The client key manager of a session's client for a cluster in mode {@code issued} (u5.md section
 * 3.2): at each handshake it hands out the session's current {@link SessionCertificate}, so a
 * renewal needs no new client; the next connection presents the new certificate. It only reads: a
 * certificate is made and renewed at the start of a call, never inside a handshake.
 *
 * <p>The JDK asks for an alias, then the key, then the chain, in separate calls; the alias names
 * the certificate's serial, and the one chosen is kept, so a renewal in between cannot pair a new
 * key with an old chain. It ignores the server's list of CA names and never acts for a server.
 */
public final class SessionKeyManager extends X509ExtendedKeyManager {

    private static final String PREFIX = "session-";

    private final Supplier<Optional<SessionCertificate>> current;
    private final AtomicReference<SessionCertificate> chosen = new AtomicReference<>();

    /**
     * @param current reads the session's current certificate for the cluster; empty once dropped
     */
    public SessionKeyManager(Supplier<Optional<SessionCertificate>> current) {
        this.current = Objects.requireNonNull(current, "current");
    }

    @Override
    public String[] getClientAliases(String keyType, Principal[] issuers) {
        String alias = choose(new String[] {keyType});
        return alias == null ? null : new String[] {alias};
    }

    @Override
    public String chooseClientAlias(String[] keyType, Principal[] issuers, Socket socket) {
        return choose(keyType);
    }

    @Override
    public String chooseEngineClientAlias(String[] keyType, Principal[] issuers, SSLEngine engine) {
        return choose(keyType);
    }

    @Override
    public X509Certificate[] getCertificateChain(String alias) {
        return find(alias).map(c -> c.chain().toArray(new X509Certificate[0])).orElse(null);
    }

    @Override
    public PrivateKey getPrivateKey(String alias) {
        return find(alias).map(SessionCertificate::privateKey).orElse(null);
    }

    @Override
    public String[] getServerAliases(String keyType, Principal[] issuers) {
        return null;
    }

    @Override
    public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
        return null;
    }

    @Override
    public String chooseEngineServerAlias(String keyType, Principal[] issuers, SSLEngine engine) {
        return null;
    }

    @Override
    public String toString() {
        return "SessionKeyManager{"
                + current.get().map(SessionCertificate::toString).orElse("none")
                + "}";
    }

    private String choose(String[] keyTypes) {
        Optional<SessionCertificate> c = current.get();

        if (c.isEmpty() || !FixedKeyManager.fitsAny(keyTypes, c.get().clientKey())) {
            return null;
        }

        chosen.set(c.get());
        return alias(c.get());
    }

    /** The certificate an alias names: the current one, else the one chosen last. */
    private Optional<SessionCertificate> find(String alias) {
        if (alias == null) {
            return Optional.empty();
        }

        Optional<SessionCertificate> c = current.get().filter(s -> alias.equals(alias(s)));

        if (c.isPresent()) {
            return c;
        }

        return Optional.ofNullable(chosen.get()).filter(s -> alias.equals(alias(s)));
    }

    private static String alias(SessionCertificate c) {
        return PREFIX + c.serialHex();
    }
}
