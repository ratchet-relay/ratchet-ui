package com.ratchetrelay.ui.mail;

import javax.net.ssl.SSLSocketFactory;

/** The {@link SmtpTls} of the JVM: its default trust store. */
final class JdkSmtpTls implements SmtpTls {

    @Override
    public SSLSocketFactory socketFactory() {
        return (SSLSocketFactory) SSLSocketFactory.getDefault();
    }
}
