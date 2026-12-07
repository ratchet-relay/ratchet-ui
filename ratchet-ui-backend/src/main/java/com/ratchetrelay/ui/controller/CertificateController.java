package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.certificate.CertificateRequest;
import com.ratchetrelay.ui.dto.certificate.CertificateResponse;
import com.ratchetrelay.ui.dto.certificate.CertificateUploadResponse;
import com.ratchetrelay.ui.dto.certificate.EnrollmentChallengeResponse;
import com.ratchetrelay.ui.dto.cluster.MeResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.EnrollmentService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.UserCertificateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's own certificate for a cluster: read, upload or replace (mode {@code
 * uploaded}), enroll or enroll again with a challenge signed in the browser (mode {@code issued}),
 * delete. An enrollment that activates the first account's pending cluster while the cluster step
 * waits finishes setup in the same transaction ({@link SetupService#clusterAdded}).
 */
@RestController
@RequestMapping("/api/clusters/{id}/certificate")
@Tag(
    name = "Certificates",
    description =
        "The signed-in user's own certificate for a cluster: upload (mode `uploaded`) or "
            + "enroll (mode `issued`), read, delete.")
public class CertificateController {

  private final UserCertificateService certificates;
  private final EnrollmentService enrollments;
  private final RightsService rights;
  private final SetupService setup;

  CertificateController(
      UserCertificateService certificates,
      EnrollmentService enrollments,
      RightsService rights,
      SetupService setup) {
    this.setup = setup;
    this.certificates = certificates;
    this.enrollments = enrollments;
    this.rights = rights;
  }

  @GetMapping
  @Operation(summary = "My certificate for a cluster")
  @ApiResponse(responseCode = "200", description = "The certificate.")
  @ApiResponse(
      responseCode = "404",
      description = "`not-found`: no such cluster, or no certificate for it.")
  CertificateResponse get(@PathVariable long id) {
    return CertificateResponse.of(
        certificates
            .find(userId(), id)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.NOT_FOUND,
                    "you have no certificate for cluster " + id)));
  }

  /** A challenge to sign for an enrollment (mode {@code issued}). */
  @PostMapping("/challenge")
  @Operation(
      summary = "A challenge to sign for an enrollment",
      description = "Mode `issued`: the browser signs it with the user's key.")
  @ApiResponse(
      responseCode = "201",
      description = "The challenge.",
      content = @Content(schema = @Schema(implementation = EnrollmentChallengeResponse.class)))
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description = "`state`: the cluster is not in mode `issued`, `cluster-pending`.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  ResponseEntity<EnrollmentChallengeResponse> challenge(
      @PathVariable long id, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            EnrollmentChallengeResponse.of(
                enrollments.challenge(userId(), request.getSession().getId(), id)));
  }

  /** 201 for a first upload or enrollment, 200 for a replace. */
  @PutMapping
  @Operation(
      summary = "Upload or enroll my certificate",
      description =
          "Mode `uploaded`: PEM and key, or PKCS#12. Mode `issued`: the signed "
              + "challenge. Checked by connecting; answered with the rights.")
  @ApiResponse(
      responseCode = "200",
      description = "Replaced.",
      content = @Content(schema = @Schema(implementation = CertificateUploadResponse.class)))
  @ApiResponse(
      responseCode = "201",
      description = "Uploaded or enrolled.",
      content = @Content(schema = @Schema(implementation = CertificateUploadResponse.class)))
  @ApiResponse(
      responseCode = "400",
      description =
          "`invalid`, `certificate-invalid`, `key-mismatch`, `no-spiffe-id`, `expired`, "
              + "`not-yet-valid`, `challenge-invalid`, `signature-invalid`, "
              + "`untrusted-certificate`, `outside-trust-domain`.")
  @ApiResponse(
      responseCode = "403",
      description = "`not-admin`: the enrollment that ends the cluster step needs admin on `*`.")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`identity-in-use`: another user holds this SPIFFE ID, `cluster-pending`, "
              + "`no-issuer`, `issuer-expired`, `state`.")
  @ApiResponse(
      responseCode = "422",
      description = "`tls-refused`: the cluster refused the certificate.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed`.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  ResponseEntity<CertificateUploadResponse> put(
      @PathVariable long id, @RequestBody CertificateRequest body, HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    CertificateUpload upload = body.toUpload();
    StoredUpload stored =
        upload.format() == CertificateUpload.Format.ENROLLMENT
            ? enrollments.enroll(
                userId, sessionId, id, upload, activated -> setup.clusterAdded(userId, activated))
            : certificates.upload(userId, sessionId, id, upload);
    rights.remember(userId, sessionId, stored.rights());
    return ResponseEntity.status(stored.replaced() ? HttpStatus.OK : HttpStatus.CREATED)
        .body(
            new CertificateUploadResponse(
                CertificateResponse.of(stored.certificate()), MeResponse.of(stored.rights())));
  }

  @DeleteMapping
  @Operation(summary = "Delete my certificate for a cluster")
  @ApiResponse(responseCode = "204", description = "Deleted.")
  @ApiResponse(
      responseCode = "404",
      description = "`not-found`: no such cluster, or no certificate for it.")
  ResponseEntity<Void> delete(@PathVariable long id) {
    certificates.delete(userId(), id);
    return ResponseEntity.noContent().build();
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
