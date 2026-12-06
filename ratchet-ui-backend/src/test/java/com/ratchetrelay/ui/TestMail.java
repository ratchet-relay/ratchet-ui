package com.ratchetrelay.ui;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * An SMTP server in the test JVM (GreenMail): plain SMTP with STARTTLS, and implicit TLS, on free
 * ports of 127.0.0.1, with one account ({@link #USER}, {@link #PASSWORD}). Its certificate is made
 * once per JVM by the JDK's {@code keytool} for {@code localhost} and 127.0.0.1 (GreenMail's own
 * names neither), and the application trusts it through {@link TestSmtpTlsSource}.
 */
public final class TestMail implements AutoCloseable {

    /** The SMTP account. */
    public static final String USER = "ui@example.com";

    /** Its password. */
    public static final String PASSWORD = "smtp-password-0123456789";

    private static final String STORE_PASSWORD = "changeit";
    private static final Pattern CODE = Pattern.compile("\\b(\\d{4}-\\d{4})\\b");
    private static final Pattern TOKEN = Pattern.compile("#token=([A-Za-z0-9_-]+)");
    private static Path keystore;
    private static SSLSocketFactory trusting;

    private final GreenMail mail;

    private TestMail(GreenMail mail) {
        this.mail = mail;
    }

    /**
     * @return a started server
     */
    public static TestMail start() {
        keystore();
        GreenMail mail =
                new GreenMail(
                        new ServerSetup[] {
                            new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP),
                            new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTPS)
                        });
        mail.start();
        mail.setUser(USER, USER, PASSWORD);
        return new TestMail(mail);
    }

    /**
     * @return the port of plain SMTP (STARTTLS offered)
     */
    public int smtpPort() {
        return mail.getSmtp().getPort();
    }

    /**
     * @return the port of implicit TLS
     */
    public int smtpsPort() {
        return mail.getSmtps().getPort();
    }

    /**
     * The body of {@code PUT .../smtp} for this server.
     *
     * @param security starttls or tls
     * @param password the password to give
     * @param testTo where the check code goes
     * @return JSON
     */
    public String settings(String security, String password, String testTo) {
        int port = "tls".equals(security) ? smtpsPort() : smtpPort();
        return "{\"enabled\":true,\"host\":\"localhost\",\"port\":"
                + port
                + ",\"security\":\""
                + security
                + "\",\"userName\":\""
                + USER
                + "\",\"password\":\""
                + password
                + "\",\"from\":\"Ratchet UI <"
                + USER
                + ">\",\"testTo\":\""
                + testTo
                + "\"}";
    }

    /**
     * Waits until this many mails in all have come in (the outbox sends in the background).
     *
     * @param count how many in all
     * @return every mail so far
     */
    public List<MimeMessage> waitFor(int count) {
        if (!mail.waitForIncomingEmail(TimeUnit.SECONDS.toMillis(20), count)) {
            throw new AssertionError(
                    "expected " + count + " mails, got " + mail.getReceivedMessages().length);
        }

        return received();
    }

    /**
     * @return every mail so far: grouped by mailbox, each mailbox oldest first (not in overall
     *     order)
     */
    public List<MimeMessage> received() {
        return List.of(mail.getReceivedMessages());
    }

    /**
     * The newest mail to an address, after waiting for a total.
     *
     * @param count how many in all
     * @param to the address
     * @return the mail
     */
    public MimeMessage last(int count, String to) {
        List<MimeMessage> all = new ArrayList<>(waitFor(count));

        for (int i = all.size() - 1; i >= 0; i--) {
            if (recipient(all.get(i)).equals(to)) {
                return all.get(i);
            }
        }

        throw new AssertionError("no mail to " + to);
    }

    /**
     * @return the check code in a mail ({@code 1234-5678})
     */
    public static String code(MimeMessage m) {
        Matcher x = CODE.matcher(text(m));

        if (!x.find()) {
            throw new AssertionError("no code in " + text(m));
        }

        return x.group(1);
    }

    /**
     * @return the token in a mail's link
     */
    public static String token(MimeMessage m) {
        Matcher x = TOKEN.matcher(text(m));

        if (!x.find()) {
            throw new AssertionError("no link in " + text(m));
        }

        return x.group(1);
    }

    /**
     * @return a mail's text
     */
    public static String text(MimeMessage m) {
        try {
            return m.getContent().toString();
        } catch (IOException | MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return a mail's subject
     */
    public static String subject(MimeMessage m) {
        try {
            return m.getSubject();
        } catch (MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return a mail's one recipient
     */
    public static String recipient(MimeMessage m) {
        try {
            return m.getAllRecipients()[0].toString();
        } catch (MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return sockets that trust this server's certificate
     */
    public static synchronized SSLSocketFactory trusting() {
        if (trusting == null) {
            try (InputStream in = Files.newInputStream(keystore())) {
                KeyStore store = KeyStore.getInstance("PKCS12");
                store.load(in, STORE_PASSWORD.toCharArray());
                TrustManagerFactory tmf =
                        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                tmf.init(store);
                SSLContext context = SSLContext.getInstance("TLS");
                context.init(null, tmf.getTrustManagers(), null);
                trusting = context.getSocketFactory();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        return trusting;
    }

    /** The certificate, made once per JVM; GreenMail reads it through its system properties. */
    private static synchronized Path keystore() {
        if (keystore == null) {
            try {
                Path dir = Files.createTempDirectory("test-smtp-tls");
                Path file = dir.resolve("smtp.p12");
                Process p =
                        new ProcessBuilder(
                                        Path.of(System.getProperty("java.home"), "bin", "keytool")
                                                .toString(),
                                        "-genkeypair",
                                        "-alias",
                                        "smtp",
                                        "-keyalg",
                                        "EC",
                                        "-groupname",
                                        "secp256r1",
                                        "-dname",
                                        "CN=localhost",
                                        "-ext",
                                        "SAN=dns:localhost,ip:127.0.0.1",
                                        "-validity",
                                        "30",
                                        "-storetype",
                                        "PKCS12",
                                        "-keystore",
                                        file.toString(),
                                        "-storepass",
                                        STORE_PASSWORD,
                                        "-keypass",
                                        STORE_PASSWORD)
                                .redirectErrorStream(true)
                                .start();
                String out = new String(p.getInputStream().readAllBytes());

                if (p.waitFor() != 0) {
                    throw new IllegalStateException("keytool failed: " + out);
                }

                System.setProperty("greenmail.tls.keystore.file", file.toString());
                System.setProperty("greenmail.tls.keystore.password", STORE_PASSWORD);
                System.setProperty("greenmail.tls.key.password", STORE_PASSWORD);
                keystore = file;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        return keystore;
    }

    @Override
    public void close() {
        mail.stop();
    }
}
