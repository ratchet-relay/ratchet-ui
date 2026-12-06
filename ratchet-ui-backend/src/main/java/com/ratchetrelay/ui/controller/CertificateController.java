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
import com.ratchetrelay.ui.service.UserCertificateService;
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
 * delete.
 */
@RestController
@RequestMapping("/api/clusters/{id}/certificate")
public class CertificateController {

    private final UserCertificateService certificates;
    private final EnrollmentService enrollments;
    private final RightsService rights;

    CertificateController(
            UserCertificateService certificates,
            EnrollmentService enrollments,
            RightsService rights) {
        this.certificates = certificates;
        this.enrollments = enrollments;
        this.rights = rights;
    }

    @GetMapping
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
    ResponseEntity<EnrollmentChallengeResponse> challenge(
            @PathVariable long id, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        EnrollmentChallengeResponse.of(
                                enrollments.challenge(userId(), request.getSession().getId(), id)));
    }

    /** 201 for a first upload or enrollment, 200 for a replace. */
    @PutMapping
    ResponseEntity<CertificateUploadResponse> put(
            @PathVariable long id,
            @RequestBody CertificateRequest body,
            HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        CertificateUpload upload = body.toUpload();
        StoredUpload stored =
                upload.format() == CertificateUpload.Format.ENROLLMENT
                        ? enrollments.enroll(userId, sessionId, id, upload)
                        : certificates.upload(userId, sessionId, id, upload);
        rights.remember(userId, sessionId, stored.rights());
        return ResponseEntity.status(stored.replaced() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(
                        new CertificateUploadResponse(
                                CertificateResponse.of(stored.certificate()),
                                MeResponse.of(stored.rights())));
    }

    @DeleteMapping
    ResponseEntity<Void> delete(@PathVariable long id) {
        certificates.delete(userId(), id);
        return ResponseEntity.noContent().build();
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }
}
