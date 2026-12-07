package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.message.PublishRequest;
import com.ratchetrelay.ui.dto.message.PublishResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.message.Published;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.MessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code POST /api/clusters/{id}/topics/{name}/messages}: publishes one message, {@code {"id":
 * "uuid" | null, "value": "...", "encoding": "utf8" | "base64"}}. The body is read here, at most
 * {@value #MAX_BODY_BYTES} bytes (a 1 MiB value in base64, and 64 KiB more), and never echoed: a
 * parse error says only that the body is not valid. Audited, never with the value.
 */
@RestController
@Tag(name = "Messages", description = "Publish one message to a topic.")
public class MessageController {

  /** The base64 form of 1 MiB, and 64 KiB for the rest of the body. */
  static final int MAX_BODY_BYTES = 4 * ((1024 * 1024 + 2) / 3) + 64 * 1024;

  private final MessageService messages;
  private final JsonMapper json;

  MessageController(MessageService messages, JsonMapper json) {
    this.messages = messages;
    this.json = json;
  }

  @PostMapping("/api/clusters/{id}/topics/{name}/messages")
  @Operation(
      summary = "Publish one message",
      description =
          "Body `{\"id\": \"uuid\" | null, \"value\": \"...\", \"encoding\": \"utf8\" | "
              + "\"base64\"}`, at most a 1 MiB value; never echoed or audited.")
  @ApiResponse(
      responseCode = "201",
      description = "Published: the message id and the result.",
      content = @Content(schema = @Schema(implementation = PublishResponse.class)))
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: the body, or a value too large (with `maxMessageBytes`).")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or topic.")
  @ApiResponse(
      responseCode = "409",
      description = "`no-certificate`, `certificate-expired`, `conflict`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  @ResponseStatus(HttpStatus.CREATED)
  PublishResponse publish(
      @PathVariable long id, @PathVariable String name, HttpServletRequest request) {
    PublishRequest body = body(request);
    Published p =
        messages.publish(
            userId(),
            request.getSession().getId(),
            id,
            name,
            body.id(),
            body.value(),
            body.encoding());
    return new PublishResponse(p.messageId(), p.result());
  }

  private PublishRequest body(HttpServletRequest request) {
    byte[] bytes;

    try (InputStream in = request.getInputStream()) {
      bytes = in.readNBytes(MAX_BODY_BYTES + 1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }

    if (bytes.length > MAX_BODY_BYTES) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "the body is larger than " + MAX_BODY_BYTES + " bytes");
    }

    try {
      PublishRequest body = json.readValue(bytes, PublishRequest.class);

      if (body == null) {
        throw new RefusedException(RefusedException.Reason.INVALID, "send a JSON object");
      }

      return body;
    } catch (JacksonException e) {
      // Never the parser's text: it may quote the value.
      throw new RefusedException(
          RefusedException.Reason.INVALID,
          "the body is not a JSON object with id, value and encoding");
    }
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
