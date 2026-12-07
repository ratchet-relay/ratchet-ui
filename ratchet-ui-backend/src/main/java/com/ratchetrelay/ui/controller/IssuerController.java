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
public class IssuerController {

  /** The largest chain taken: four certificates fit many times over. */
  private static final int MAX_CHAIN = 64 * 1024;

  private final IssuerService issuers;

  IssuerController(IssuerService issuers) {
    this.issuers = issuers;
  }

  @GetMapping
  IssuerResponse get(@PathVariable long id) {
    return IssuerResponse.of(issuers.status(userId(), admin(), id));
  }

  @PutMapping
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
  ResponseEntity<Void> discard(@PathVariable long id, HttpServletRequest request) {
    issuers.discard(userId(), request.getSession().getId(), admin(), id);
    return ResponseEntity.noContent().build();
  }

  private static boolean admin() {
    return Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
