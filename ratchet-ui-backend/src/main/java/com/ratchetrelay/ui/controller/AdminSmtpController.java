package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.support.SmtpForms;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mail settings after setup ({@code *} admins), with the SMTP step's bodies: new settings wait for
 * their check code while the settings in use stay.
 */
@RestController
@RequestMapping("/api/admin/smtp")
public class AdminSmtpController {

    private final SmtpForms smtp;

    AdminSmtpController(MailSettingService settings, MailSetupService setup) {
        this.smtp = new SmtpForms(settings, setup);
    }

    @GetMapping
    SmtpResponse smtp(HttpServletRequest request) {
        return smtp.view(request);
    }

    @PutMapping
    ResponseEntity<SmtpResponse> setSmtp(
            @RequestBody SmtpRequest body, HttpServletRequest request) {
        return smtp.put(body, request);
    }

    @PostMapping("/confirm")
    SmtpResponse confirm(@RequestBody SmtpForms.SmtpCodeRequest body, HttpServletRequest request) {
        return smtp.confirm(body, request);
    }
}
