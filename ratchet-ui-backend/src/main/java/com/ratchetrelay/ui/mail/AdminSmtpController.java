package com.ratchetrelay.ui.mail;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mail settings after setup ({@code *} admins), with step 8's bodies: new settings wait for their
 * check code while the settings in use stay.
 */
@RestController
@RequestMapping("/api/admin/smtp")
public class AdminSmtpController {

    private final SmtpForms smtp;

    AdminSmtpController(MailSettings settings, MailSetup setup) {
        this.smtp = new SmtpForms(settings, setup);
    }

    @GetMapping
    SmtpView smtp(HttpServletRequest request) {
        return smtp.view(request);
    }

    @PutMapping
    ResponseEntity<SmtpView> setSmtp(@RequestBody SmtpRequest body, HttpServletRequest request) {
        return smtp.put(body, request);
    }

    @PostMapping("/confirm")
    SmtpView confirm(@RequestBody SmtpForms.SmtpCodeRequest body, HttpServletRequest request) {
        return smtp.confirm(body, request);
    }
}
