package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.impl.MailSettingServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** What the setup step and the admin API share: a PUT of the mail settings, and the code back. */
public final class SmtpForms {

    private final MailSettingService settings;
    private final MailSetupService setup;

    /**
     * @param settings the mail settings
     * @param setup turning mail on and off
     */
    public SmtpForms(MailSettingService settings, MailSetupService setup) {
        this.settings = settings;
        this.setup = setup;
    }

    /**
     * The settings as this session sees them.
     *
     * @param request the request (its session owns a waiting check)
     * @return the view
     */
    public SmtpResponse view(HttpServletRequest request) {
        return SmtpResponse.of(settings, setup.pendingTo(owner(request)));
    }

    /**
     * Off: at once (200). On: a code goes to {@code testTo} with the new settings (202); they count
     * once the code comes back.
     *
     * @param body the request
     * @param request the request
     * @return the view
     */
    public ResponseEntity<SmtpResponse> put(SmtpRequest body, HttpServletRequest request) {
        if (body.enabled() == null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "enabled is needed: true or false");
        }

        if (!body.enabled()) {
            setup.turnOff();
            return ResponseEntity.ok(view(request));
        }

        if (settings.isPreset()) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET,
                    "set by " + MailSettingServiceImpl.PREFIX + ".*");
        }

        SmtpSettings wanted = body.settings(settings.stored());
        setup.start(wanted, body.testTo(), owner(request), request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(view(request));
    }

    /**
     * The code from the check mail: the settings it went out with are turned on.
     *
     * @param body the code
     * @param request the request
     * @return the view
     */
    public SmtpResponse confirm(SmtpCodeRequest body, HttpServletRequest request) {
        setup.confirm(body.code(), owner(request));
        return view(request);
    }

    private static String owner(HttpServletRequest request) {
        return request.getSession(true).getId();
    }

    /**
     * {@code POST .../smtp/confirm}.
     *
     * @param code the code from the check mail
     */
    public record SmtpCodeRequest(String code) {}
}
