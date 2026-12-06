package com.ratchetrelay.ui.mail;

import javax.net.ssl.SSLSocketFactory;

/**
 * The TLS sockets mail goes out over. The default trusts what the JVM trusts (its trust store,
 * which an operator extends with a private CA through {@code javax.net.ssl.trustStore}); host names
 * are checked.
 */
public interface SmtpTls {

    /**
     * The socket factory for STARTTLS and implicit TLS.
     *
     * @return the factory
     */
    SSLSocketFactory socketFactory();
}
