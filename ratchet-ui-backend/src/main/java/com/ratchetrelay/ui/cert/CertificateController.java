package com.ratchetrelay.ui.cert;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.rights.MeResponse;
import com.ratchetrelay.ui.rights.RightsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own certificate for a cluster: read, upload or replace, delete. */
@RestController
@RequestMapping("/api/clusters/{id}/certificate")
public class CertificateController {

    private final UserCertificates certificates;
    private final RightsService rights;

    CertificateController(UserCertificates certificates, RightsService rights) {
        this.certificates = certificates;
        this.rights = rights;
    }

    @GetMapping
    CertificateView get(@PathVariable long id) {
        return CertificateView.of(
                certificates
                        .find(userId(), id)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NOT_FOUND,
                                        "you have no certificate for cluster " + id)));
    }

    /** 201 for a first upload, 200 for a replace. */
    @PutMapping
    ResponseEntity<UploadResponse> put(
            @PathVariable long id, @RequestBody CertificateBody body, HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        StoredUpload stored = certificates.upload(userId, sessionId, id, body.toUpload());
        rights.remember(userId, sessionId, stored.rights());
        return ResponseEntity.status(stored.replaced() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(
                        new UploadResponse(
                                CertificateView.of(stored.certificate()),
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

    /**
     * An upload's answer.
     *
     * @param certificate the certificate as stored
     * @param me the rights read with it
     */
    record UploadResponse(CertificateView certificate, MeResponse me) {}
}
