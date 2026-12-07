package com.ratchetrelay.ui.dto.common;

import com.ratchetrelay.ui.dto.topic.TopicAlterResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * The body of every error answer: an RFC 9457 problem detail ({@code application/problem+json})
 * with the UI's own fields. Documents the shape for the OpenAPI document only; the answers are
 * built as {@code ProblemDetail} ({@code ApiExceptionHandler}) or written by filters ({@code
 * Problems}). Only the fields a problem has are present.
 *
 * @param type the problem type, {@code about:blank}
 * @param title the status's reason phrase
 * @param status the HTTP status
 * @param detail a fixed text in plain words, never a secret or the SDK's message
 * @param instance the request path
 * @param reason why, lower case with dashes ({@code locked}, {@code stale-version}, ...)
 * @param retryable whether the same call may succeed later
 * @param code the server's error code, for a refused cluster call
 * @param rightsChanged after a {@code denied}: whether the user's rights on the cluster changed
 * @param unlockWith with {@code locked}: what the user can unlock with ({@code passkey}, {@code
 *     passphrase})
 * @param version with {@code stale-version}: the version now current
 * @param impact with {@code confirm-reduction}: what the change would remove
 * @param notAfter with an expired certificate or intermediate: when it expired
 * @param enroll with {@code no-certificate} on an issued cluster: the user enrolls instead
 * @param maxMessageBytes with a message too large: the largest the cluster takes
 * @param smtpReply with {@code smtp-failed}: the mail server's reply
 */
@Schema(name = "Problem", description = "An RFC 9457 problem detail with the UI's own fields.")
public record ProblemResponse(
    String type,
    String title,
    int status,
    String detail,
    String instance,
    @Schema(description = "Why, lower case with dashes.", example = "stale-version") String reason,
    Boolean retryable,
    String code,
    Boolean rightsChanged,
    List<String> unlockWith,
    Long version,
    TopicAlterResponse impact,
    String notAfter,
    Boolean enroll,
    Integer maxMessageBytes,
    String smtpReply) {}
