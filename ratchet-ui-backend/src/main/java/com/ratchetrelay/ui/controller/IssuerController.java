package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.issuer.IssuerChainRequest;
import com.ratchetrelay.ui.dto.issuer.IssuerRekeyRequest;
import com.ratchetrelay.ui.dto.issuer.IssuerResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.IssuerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The issuer of a cluster in mode {@code issued} (u5.md section 2): read it, upload the operator's
 * signed chain, rekey, drop a waiting key. Who may: {@link IssuerService}.
 */
@RestController
@RequestMapping("/api/clusters/{id}/issuer")
@Tag(
    name = "Issuers",
    description =
        "The UI's intermediate CA of a cluster in mode `issued`: CSR, the operator's "
            + "signed chain, rekey.")
public class IssuerController {

  /** The largest chain taken: four certificates fit many times over. */
  private static final int MAX_CHAIN = 64 * 1024;

  private final IssuerService issuers;

  IssuerController(IssuerService issuers) {
    this.issuers = issuers;
  }

  @GetMapping
  @Operation(
      summary = "The cluster's issuer",
      description = "The active intermediate and a waiting key with its CSR.")
  @ApiResponse(responseCode = "200", description = "The issuer.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description = "`state`: not in mode `issued`, `noCertificate`, `clusterPending`.")
  IssuerResponse get(@PathVariable long id) {
    return IssuerResponse.of(issuers.status(userId(), admin(), id));
  }

  @PutMapping
  @Operation(
      summary = "Upload the signed chain",
      description = "The operator's `NAME-chain.pem` for the waiting key, at most 64 KiB.")
  @ApiResponse(responseCode = "200", description = "The issuer, the chain active.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`, `issuerInvalid`, `issuerKeyMismatch`.")
  @ApiResponse(
      responseCode = "403",
      description = "`notAdmin`: needs admin on `*` there (or the pending cluster's creator).")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(responseCode = "409", description = "`state`, `clusterPending`.")
  IssuerResponse upload(
      @PathVariable long id, @RequestBody IssuerChainRequest body, HttpServletRequest request) {
    if (body.chain() == null || body.chain().isBlank()) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "chain: the signed chain is needed (NAME-chain.pem)");
    }

    if (body.chain().length() > MAX_CHAIN) {
      throw new RefusedException(RefusedException.Reason.INVALID, "chain: at most 64 KiB");
    }

    return IssuerResponse.of(
        issuers.upload(userId(), request.getSession().getId(), admin(), id, body.chain()));
  }

  /** A new waiting key; the optional body says where it is kept (else where the active one is). */
  @PostMapping("/rekey")
  @Operation(
      summary = "Make a new waiting key",
      description =
          "Kept where the body's `issuerKeyStore` says, else where the active one is; "
              + "answered with its CSR.")
  @ApiResponse(
      responseCode = "201",
      description = "The issuer with the waiting key.",
      content = @Content(schema = @Schema(implementation = IssuerResponse.class)))
  @ApiResponse(responseCode = "400", description = "`keyStoreUnavailable`.")
  @ApiResponse(
      responseCode = "403",
      description = "`notAdmin`: needs admin on `*` there (or the pending cluster's creator).")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description = "`exists`: a key already waits; `state`, `clusterPending`.")
  ResponseEntity<IssuerResponse> rekey(
      @PathVariable long id,
      @RequestBody(required = false) IssuerRekeyRequest body,
      HttpServletRequest request) {
    String sessionId = request.getSession().getId();
    IssuerKeyStore store = body == null ? null : body.issuerKeyStore();
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(IssuerResponse.of(issuers.rekey(userId(), sessionId, admin(), id, store)));
  }

  @DeleteMapping("/waiting")
  @Operation(summary = "Drop the waiting key")
  @ApiResponse(responseCode = "204", description = "Dropped.")
  @ApiResponse(
      responseCode = "403",
      description = "`notAdmin`: needs admin on `*` there (or the pending cluster's creator).")
  @ApiResponse(
      responseCode = "404",
      description = "`notFound`: no such cluster, or no waiting key.")
  @ApiResponse(responseCode = "409", description = "`state`, `clusterPending`.")
  ResponseEntity<Void> discard(@PathVariable long id, HttpServletRequest request) {
    issuers.discard(userId(), request.getSession().getId(), admin(), id);
    return ResponseEntity.noContent().build();
  }

  private static boolean admin() {
    return Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }
}
