package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.MessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/clusters/{id}/transactions/{txid}/commit} and {@code /rollback}: decide a
 * prepared transaction by its id (24 lowercase hexadecimal characters). There is no list: the ids
 * come from the operator. Audited.
 */
@RestController
@Tag(
    name = "Transactions",
    description = "Commit or roll back a prepared transaction by its id (no list exists).")
public class TransactionController {

  private final MessageService messages;

  TransactionController(MessageService messages) {
    this.messages = messages;
  }

  @PostMapping("/api/clusters/{id}/transactions/{txid}/commit")
  @Operation(
      summary = "Commit a prepared transaction",
      description = "The id is 24 lowercase hexadecimal characters, from the operator.")
  @ApiResponse(responseCode = "204", description = "Committed.")
  @ApiResponse(responseCode = "400", description = "`invalid`: not a transaction id.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster or transaction.")
  @ApiResponse(
      responseCode = "409",
      description = "`noCertificate`, `certificateExpired`, `conflict`.")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @ClusterCallResponses
  void commit(@PathVariable long id, @PathVariable String txid, HttpServletRequest request) {
    messages.commit(userId(), request.getSession().getId(), id, txid);
  }

  @PostMapping("/api/clusters/{id}/transactions/{txid}/rollback")
  @Operation(
      summary = "Roll back a prepared transaction",
      description = "The id is 24 lowercase hexadecimal characters, from the operator.")
  @ApiResponse(responseCode = "204", description = "Rolled back.")
  @ApiResponse(responseCode = "400", description = "`invalid`: not a transaction id.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster or transaction.")
  @ApiResponse(
      responseCode = "409",
      description = "`noCertificate`, `certificateExpired`, `conflict`.")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @ClusterCallResponses
  void rollback(@PathVariable long id, @PathVariable String txid, HttpServletRequest request) {
    messages.rollback(userId(), request.getSession().getId(), id, txid);
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }
}
