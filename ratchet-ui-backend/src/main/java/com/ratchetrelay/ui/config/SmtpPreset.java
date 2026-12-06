package com.ratchetrelay.ui.config;

/**
 * The {@code ratchet.ui.smtp.*} properties as bound. A record only for Spring's binder.
 *
 * @param enabled false presets "no mail"
 * @param host the host
 * @param port the port
 * @param security starttls, tls or none
 * @param userName the user name
 * @param password the password
 * @param from the from address
 */
public record SmtpPreset(
        Boolean enabled,
        String host,
        Integer port,
        String security,
        String userName,
        String password,
        String from) {

    @Override
    public String toString() {
        return "SmtpPreset{host=" + host + ", password=(hidden)}";
    }
}
