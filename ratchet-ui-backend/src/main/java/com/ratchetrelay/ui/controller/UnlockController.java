package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.unlock.PasskeyCredentialRequest;
import com.ratchetrelay.ui.dto.unlock.PasskeyLabelRequest;
import com.ratchetrelay.ui.dto.unlock.PasskeyOptionsResponse;
import com.ratchetrelay.ui.dto.unlock.PasskeyRegisteredResponse;
import com.ratchetrelay.ui.dto.unlock.PasskeyResponse;
import com.ratchetrelay.ui.dto.unlock.PassphraseRequest;
import com.ratchetrelay.ui.dto.unlock.UnlockRequest;
import com.ratchetrelay.ui.dto.unlock.UnlockResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.UnlockMethodService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The B unlock of the signed-in user (U3a): passkeys (two ceremonies to enroll: create, then the
 * PRF), the passphrase, unlocking and locking the session. An active user (the wizard's unlock
 * step: the setup session signed in as the first user). A ceremony's options wait in the session
 * and are used once.
 */
@RestController
@RequestMapping("/api/session")
@Tag(
    name = "Unlock methods",
    description =
        "Passkeys with PRF and the passphrase that unlock the user's stored keys; unlocking and"
            + " locking the session.")
public class UnlockController {

  private final UnlockMethodService methods;
  private final JsonMapper json;

  UnlockController(UnlockMethodService methods, JsonMapper json) {
    this.methods = methods;
    this.json = json;
  }

  /** The user's enrolled passkeys. */
  @GetMapping("/passkeys")
  @Operation(summary = "My passkeys")
  @ApiResponse(responseCode = "200", description = "The enrolled passkeys.")
  List<PasskeyResponse> passkeys() {
    List<PasskeyResponse> out = new ArrayList<>();

    for (Passkey p : methods.passkeys(userId())) {
      out.add(PasskeyResponse.of(p));
    }

    return out;
  }

  /**
   * Enrollment, first ceremony: creation options. 423 when the user has a method and the session is
   * locked.
   */
  @PostMapping("/passkeys/options")
  @Operation(
      summary = "Start enrolling a passkey",
      description =
          "First ceremony: the WebAuthn creation options, kept in the session for one use.")
  @ApiResponse(responseCode = "200", description = "The creation options.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the label.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: the user has an unlock method and the session is locked.")
  PasskeyOptionsResponse enrollOptions(
      @RequestBody PasskeyLabelRequest body, HttpServletRequest request) {
    PasskeyCeremony c = methods.enrollOptions(userId(), sessionId(request), body.label());
    return keep(c, request);
  }

  /** Enrollment: the new passkey; answers the PRF ceremony's options and the passkey's id. */
  @PostMapping("/passkeys")
  @Operation(
      summary = "Register the new passkey",
      description = "Answers the passkey's id and the PRF ceremony's options (second ceremony).")
  @ApiResponse(responseCode = "200", description = "The passkey's id and the PRF options.")
  @ApiResponse(responseCode = "400", description = "`invalid`, `webauthnFailed`.")
  @ApiResponse(responseCode = "409", description = "`state`: no creation ceremony waits.")
  PasskeyRegisteredResponse register(
      @RequestBody PasskeyCredentialRequest body, HttpServletRequest request) {
    PasskeyCeremony creation = take(PasskeyCeremony.Kind.CREATE, request);
    PasskeyCeremony prf = methods.register(userId(), creation, credential(body));
    PasskeyOptionsResponse options = keep(prf, request);
    return new PasskeyRegisteredResponse(prf.passkeyId().orElseThrow(), options.publicKey());
  }

  /**
   * Enrollment, second ceremony: the PRF output wraps the data key; without one the passkey only
   * signs in.
   */
  @PostMapping("/passkeys/{id}/prf")
  @Operation(
      summary = "Finish enrolling a passkey",
      description =
          "Second ceremony: the PRF output wraps the data key; without one the passkey only signs"
              + " in.")
  @ApiResponse(responseCode = "201", description = "The enrolled passkey.")
  @ApiResponse(responseCode = "400", description = "`invalid` (the PRF output), `webauthnFailed`.")
  @ApiResponse(
      responseCode = "409",
      description = "`state`: no PRF ceremony for this passkey waits, or it is enrolled already.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: the user has an unlock method and the session is locked.")
  ResponseEntity<PasskeyResponse> finishEnrollment(
      @PathVariable long id,
      @RequestBody PasskeyCredentialRequest body,
      HttpServletRequest request) {
    PasskeyCeremony c = take(PasskeyCeremony.Kind.ENROLL_PRF, request);

    if (c.passkeyId().orElse(-1L) != id) {
      throw new RefusedException(
          RefusedException.Reason.STATE, "no enrollment of passkey " + id + " waits");
    }

    Passkey p =
        methods.finishEnrollment(
            userId(),
            sessionId(request),
            c,
            credential(body),
            prf(body.prf()),
            request.getRemoteAddr());
    return ResponseEntity.status(HttpStatus.CREATED).body(PasskeyResponse.of(p));
  }

  /** Renames a passkey: its label only, so the session need not be unlocked. */
  @PatchMapping("/passkeys/{id}")
  @Operation(summary = "Rename a passkey", description = "Its label only; no unlock is needed.")
  @ApiResponse(responseCode = "200", description = "The passkey, renamed.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the label.")
  @ApiResponse(responseCode = "404", description = "`notFound`.")
  PasskeyResponse renamePasskey(@PathVariable long id, @RequestBody PasskeyLabelRequest body) {
    return PasskeyResponse.of(methods.renamePasskey(userId(), id, body.label()));
  }

  /** Deletes a passkey. */
  @DeleteMapping("/passkeys/{id}")
  @Operation(summary = "Delete a passkey")
  @ApiResponse(responseCode = "204", description = "Deleted.")
  @ApiResponse(responseCode = "404", description = "`notFound`.")
  @ApiResponse(
      responseCode = "409",
      description = "`lastUnlockMethod`: stored keys need it, and it is the last that unlocks.")
  ResponseEntity<Void> deletePasskey(@PathVariable long id) {
    methods.deletePasskey(userId(), id);
    return ResponseEntity.noContent().build();
  }

  /** Sets or replaces the passphrase. 423 when the user has a method and the session is locked. */
  @PutMapping("/passphrase")
  @Operation(summary = "Set or replace the passphrase")
  @ApiResponse(responseCode = "204", description = "Set.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: 12 to 200 characters, not the sign-in password.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: the user has an unlock method and the session is locked.")
  ResponseEntity<Void> setPassphrase(
      @RequestBody PassphraseRequest body, HttpServletRequest request) {
    methods.setPassphrase(
        userId(), sessionId(request), chars(body.passphrase()), request.getRemoteAddr());
    return ResponseEntity.noContent().build();
  }

  /** Deletes the passphrase. */
  @DeleteMapping("/passphrase")
  @Operation(summary = "Delete the passphrase")
  @ApiResponse(responseCode = "204", description = "Deleted.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no passphrase is set.")
  @ApiResponse(
      responseCode = "409",
      description = "`lastUnlockMethod`: stored keys need it, and it is the last that unlocks.")
  ResponseEntity<Void> deletePassphrase() {
    methods.deletePassphrase(userId());
    return ResponseEntity.noContent().build();
  }

  /** Unlock with a passkey: request options for the user's passkeys that unlock. */
  @PostMapping("/unlock/options")
  @Operation(
      summary = "Start unlocking with a passkey",
      description = "The WebAuthn request options for the user's passkeys that unlock.")
  @ApiResponse(responseCode = "200", description = "The request options.")
  @ApiResponse(responseCode = "409", description = "`noUnlockMethod`: no passkey unlocks.")
  PasskeyOptionsResponse unlockOptions(HttpServletRequest request) {
    return keep(methods.unlockOptions(userId()), request);
  }

  /** Unlocks the session with a passkey (and its PRF output) or the passphrase. */
  @PostMapping("/unlock")
  @Operation(
      summary = "Unlock the session",
      description = "With a passkey and its PRF output, or with the passphrase.")
  @ApiResponse(responseCode = "200", description = "The session's unlock state.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`, `unlockFailed` (one answer for both methods), `webauthnFailed`.")
  @ApiResponse(
      responseCode = "409",
      description = "`noUnlockMethod` (none set, or this passkey does not unlock), `state`.")
  @ApiResponse(responseCode = "429", description = "`limited`: too many failed unlocks.")
  UnlockResponse unlock(@RequestBody UnlockRequest body, HttpServletRequest request) {
    long user = userId();
    String session = sessionId(request);

    if ("passkey".equals(body.method())) {
      PasskeyCeremony c = take(PasskeyCeremony.Kind.UNLOCK, request);
      methods.unlockWithPasskey(
          user,
          session,
          c,
          credential(new PasskeyCredentialRequest(body.credential(), null)),
          prf(body.prf()),
          request.getRemoteAddr());
    } else if ("passphrase".equals(body.method())) {
      methods.unlockWithPassphrase(
          user, session, chars(body.passphrase()), request.getRemoteAddr());
    } else {
      throw new RefusedException(RefusedException.Reason.INVALID, "method: passkey or passphrase");
    }

    return UnlockResponse.of(methods.state(user, session));
  }

  /** Locks the session: its data key goes; the user stays signed in. */
  @PostMapping("/lock")
  @Operation(
      summary = "Lock the session",
      description = "The data key goes; the user stays signed in.")
  @ApiResponse(responseCode = "204", description = "Locked.")
  ResponseEntity<Void> lock(HttpServletRequest request) {
    methods.lock(userId(), sessionId(request));
    return ResponseEntity.noContent().build();
  }

  private PasskeyOptionsResponse keep(PasskeyCeremony c, HttpServletRequest request) {
    request.getSession().setAttribute(c.attribute(), c);
    return new PasskeyOptionsResponse(json.readTree(c.json()));
  }

  /**
   * Takes the ceremony of a kind waiting in the session (once).
   *
   * @param kind the kind
   * @param request the request
   * @return the ceremony
   * @throws RefusedException STATE when none waits
   */
  static PasskeyCeremony take(PasskeyCeremony.Kind kind, HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    Object c = session == null ? null : session.getAttribute(PasskeyCeremony.attribute(kind));

    if (session != null) {
      session.removeAttribute(PasskeyCeremony.attribute(kind));
    }

    if (!(c instanceof PasskeyCeremony ceremony)) {
      throw new RefusedException(
          RefusedException.Reason.STATE, "no passkey ceremony waits: ask for its options first");
    }

    return ceremony;
  }

  /**
   * The PRF output from its base64url form.
   *
   * @param prf base64url, or null
   * @return the bytes, or null
   * @throws RefusedException INVALID when it is not base64url
   */
  static byte[] prf(String prf) {
    if (prf == null || prf.isEmpty()) {
      return null;
    }

    try {
      return Base64.getUrlDecoder().decode(prf);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, "prf: base64url is needed");
    }
  }

  static JsonNode credential(PasskeyCredentialRequest body) {
    if (body.credential() == null || !body.credential().isObject()) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "credential: a WebAuthn credential is needed");
    }

    return body.credential();
  }

  private static char[] chars(String s) {
    if (s == null) {
      throw new RefusedException(RefusedException.Reason.INVALID, "passphrase: needed");
    }

    return s.toCharArray();
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }

  private static String sessionId(HttpServletRequest request) {
    return request.getSession().getId();
  }
}
