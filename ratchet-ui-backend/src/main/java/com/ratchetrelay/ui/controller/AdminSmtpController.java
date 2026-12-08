package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.support.SmtpForms;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(
    name = "Admin SMTP",
    description = "Mail settings after setup; new settings wait for their check code.")
public class AdminSmtpController {

  private final SmtpForms smtp;

  AdminSmtpController(MailSettingService settings, MailSetupService setup) {
    this.smtp = new SmtpForms(settings, setup);
  }

  @GetMapping
  @Operation(summary = "The mail settings")
  @ApiResponse(
      responseCode = "200",
      description = "The settings in use and any waiting for their code.")
  SmtpResponse smtp(HttpServletRequest request) {
    return smtp.view(request);
  }

  @PutMapping
  @Operation(
      summary = "Change the mail settings",
      description =
          "Off takes effect at once; on sends a code with the new settings to `testTo`, and they"
              + " count once the code comes back.")
  @ApiResponse(responseCode = "200", description = "Mail turned off.")
  @ApiResponse(
      responseCode = "202",
      description = "The check mail went out; the new settings wait for its code.",
      content = @Content(schema = @Schema(implementation = SmtpResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`preset` (set by properties), `mailRequired` (mail off while local accounts are on),"
              + " `state` (local accounts must confirm their address).")
  @ApiResponse(responseCode = "429", description = "`limited`: too many check mails.")
  @ApiResponse(responseCode = "502", description = "`smtpFailed`: the mail server refused.")
  ResponseEntity<SmtpResponse> setSmtp(@RequestBody SmtpRequest body, HttpServletRequest request) {
    return smtp.put(body, request);
  }

  @PostMapping("/confirm")
  @Operation(summary = "Confirm the mail settings with the code from the check mail")
  @ApiResponse(responseCode = "200", description = "The settings are in use.")
  @ApiResponse(responseCode = "400", description = "`codeWrong`.")
  @ApiResponse(responseCode = "409", description = "`state`: no check waits.")
  SmtpResponse confirm(@RequestBody SmtpForms.SmtpCodeRequest body, HttpServletRequest request) {
    return smtp.confirm(body, request);
  }
}
