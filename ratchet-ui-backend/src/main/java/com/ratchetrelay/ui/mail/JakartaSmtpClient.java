package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.mail.MailMessage;
import com.ratchetrelay.ui.model.mail.SmtpSecurity;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.regex.Pattern;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * The {@link SmtpClient} over Spring's {@link JavaMailSenderImpl} (Jakarta Mail), a new sender for
 * each mail so a settings change counts at once.
 */
public final class JakartaSmtpClient implements SmtpClient {

    /** Connect timeout, milliseconds. */
    static final int CONNECT_TIMEOUT = 5_000;

    /** Read and write timeout, milliseconds. */
    static final int IO_TIMEOUT = 10_000;

    private static final Pattern REPLY = Pattern.compile("[2-5][0-9][0-9][ -]");

    private final SmtpTls tls;

    public JakartaSmtpClient(SmtpTls tls) {
        this.tls = tls;
    }

    @Override
    public void send(SmtpSettings settings, MailMessage message) {
        JavaMailSenderImpl sender = sender(settings);

        try {
            MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(mime, false, StandardCharsets.UTF_8.name());
            helper.setFrom(settings.from());
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(message.text(), false);
            mime.setHeader("Auto-Submitted", "auto-generated");
            sender.send(mime);
        } catch (MessagingException e) {
            throw new SmtpFailedException(
                    "the mail could not be made: " + e.getClass().getSimpleName(), null);
        } catch (MailAuthenticationException e) {
            throw new SmtpFailedException(
                    "the SMTP server refused the user name or password", serverReply(e.getCause()));
        } catch (MailSendException e) {
            Exception cause =
                    e.getFailedMessages().isEmpty()
                            ? null
                            : e.getFailedMessages().values().iterator().next();
            throw new SmtpFailedException(
                    "the SMTP server could not be reached or refused the mail",
                    serverReply(cause == null ? e.getCause() : cause));
        } catch (MailException e) {
            throw new SmtpFailedException("the mail could not be sent", serverReply(e.getCause()));
        }
    }

    private JavaMailSenderImpl sender(SmtpSettings settings) {
        boolean implicit = settings.security() == SmtpSecurity.TLS;
        String protocol = implicit ? "smtps" : "smtp";
        String p = "mail." + protocol + ".";
        Properties props = new Properties();
        props.put("mail.transport.protocol", protocol);
        props.put(p + "connectiontimeout", Integer.toString(CONNECT_TIMEOUT));
        props.put(p + "timeout", Integer.toString(IO_TIMEOUT));
        props.put(p + "writetimeout", Integer.toString(IO_TIMEOUT));
        props.put(p + "auth", Boolean.toString(settings.userName().isPresent()));

        if (settings.security() != SmtpSecurity.NONE) {
            props.put(p + "ssl.socketFactory", tls.socketFactory());
            props.put(p + "ssl.checkserveridentity", "true");
        }

        if (settings.security() == SmtpSecurity.STARTTLS) {
            props.put(p + "starttls.enable", "true");
            props.put(p + "starttls.required", "true");
        }

        if (implicit) {
            props.put(p + "ssl.enable", "true");
        }

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setProtocol(protocol);
        sender.setHost(settings.host());
        sender.setPort(settings.port());
        sender.setUsername(settings.userName().orElse(null));
        sender.setPassword(settings.password().orElse(null));
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        sender.setJavaMailProperties(props);
        return sender;
    }

    /**
     * The server's own reply, when the failure carries one; never anything we sent. Jakarta Mail
     * puts the server's reply ("535 5.7.8 ...", "550 ...") in the message of the exceptions it
     * raises for a refusal.
     */
    private static String serverReply(Throwable t) {
        for (Throwable c = t; c != null; c = next(c)) {
            if (c instanceof MessagingException) {
                String line = firstLine(c.getMessage());

                if (REPLY.matcher(line).lookingAt()) {
                    return line;
                }
            }
        }

        return null;
    }

    private static Throwable next(Throwable c) {
        if (c instanceof MessagingException m
                && m.getNextException() != null
                && m.getNextException() != c) {
            return m.getNextException();
        }

        return c.getCause() == c ? null : c.getCause();
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "";
        }

        int nl = s.indexOf('\n');
        return (nl < 0 ? s : s.substring(0, nl)).strip();
    }
}
