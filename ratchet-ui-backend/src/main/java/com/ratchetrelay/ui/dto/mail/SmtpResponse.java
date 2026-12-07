package com.ratchetrelay.ui.dto.mail;

import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.service.MailSettingService;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The mail settings as the API shows them; never the password.
 *
 * @param enabled on or off; null before the wizard's SMTP step
 * @param host the host
 * @param port the port
 * @param security starttls, tls or none
 * @param userName the user name
 * @param passwordSet whether a password is kept
 * @param from the from address
 * @param preset set by properties (not changed here)
 * @param pendingTo where a check code waiting for this session went, or null
 */
public record SmtpResponse(
    @Nullable Boolean enabled,
    @Nullable String host,
    @Nullable Integer port,
    @Nullable String security,
    @Nullable String userName,
    boolean passwordSet,
    @Nullable String from,
    boolean preset,
    @Nullable String pendingTo) {

  /**
   * @param settings the mail settings
   * @param pendingTo where this session's waiting check went
   * @return the view
   */
  public static SmtpResponse of(MailSettingService settings, Optional<String> pendingTo) {
    Optional<SmtpSettings> s = settings.stored();
    return new SmtpResponse(
        settings.enabled().orElse(null),
        s.map(SmtpSettings::host).orElse(null),
        s.map(SmtpSettings::port).orElse(null),
        s.map(x -> x.security().id()).orElse(null),
        s.flatMap(SmtpSettings::userName).orElse(null),
        s.flatMap(SmtpSettings::password).isPresent(),
        s.map(SmtpSettings::from).orElse(null),
        settings.isPreset(),
        pendingTo.orElse(null));
  }
}
