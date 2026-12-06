package com.ratchetrelay.ui.dto.mail;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.mail.SmtpSecurity;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import java.util.Optional;

/**
 * {@code PUT /api/setup/smtp} and {@code /api/admin/smtp}. {@code enabled} false turns mail off
 * (only that field counts). Otherwise the settings, and {@code testTo}: where the check code goes.
 * {@code port} left out: the security's usual port. {@code password} left out: the stored one stays
 * (when a user name is given); empty: none.
 *
 * @param enabled on or off
 * @param host the host
 * @param port the port
 * @param security starttls (default), tls or none
 * @param userName the user name, or null for no sign-in
 * @param password the password
 * @param from the from address
 * @param testTo where the check code goes
 */
public record SmtpRequest(
        Boolean enabled,
        String host,
        Integer port,
        String security,
        String userName,
        String password,
        String from,
        String testTo) {

    /**
     * The settings this asks for.
     *
     * @param stored the settings kept now (their password stays when none is given)
     * @return the settings
     * @throws RefusedException INVALID
     */
    public SmtpSettings settings(Optional<SmtpSettings> stored) {
        try {
            String pw = password;
            boolean hasUser = userName != null && !userName.isBlank();

            if (pw == null && hasUser) {
                pw = stored.flatMap(SmtpSettings::password).orElse(null);
            }

            return SmtpSettings.builder()
                    .host(host)
                    .port(port)
                    .security(security == null ? null : SmtpSecurity.fromId(security))
                    .userName(hasUser ? userName : null)
                    .password(hasUser ? pw : null)
                    .from(from)
                    .build();
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }
    }

    @Override
    public String toString() {
        return "SmtpRequest{enabled=" + enabled + ", host=" + host + ", password=(hidden)}";
    }
}
