package com.ratchetrelay.ui.dto.common;

import com.ratchetrelay.ui.dto.topic.TopicAlterResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The body of every error answer: an RFC 9457 problem detail ({@code application/problem+json})
 * with the UI's own fields. Documents the shape for the OpenAPI document only; the answers are
 * built as {@code ProblemDetail} ({@code ApiExceptionHandler}) or written by filters ({@code
 * Problems}). Only the fields a problem has are present.
 *
 * @param type the problem type, {@code about:blank}: written by the filters, left out by Spring's
 *     answers (which leave out the default type)
 * @param title the status's reason phrase
 * @param status the HTTP status
 * @param detail a fixed text in plain words, never a secret or the SDK's message
 * @param instance the request path
 * @param reason why, lower camel case ({@code locked}, {@code staleVersion}, ...)
 * @param retryable whether the same call may succeed later
 * @param code the server's error code, for a refused cluster call
 * @param rightsChanged after a {@code denied}: whether the user's rights on the cluster changed
 * @param unlockWith with {@code locked}: what the user can unlock with ({@code passkey}, {@code
 *     passphrase})
 * @param version with {@code staleVersion}: the version now current
 * @param impact with {@code confirmReduction}: what the change would remove
 * @param notAfter with an expired certificate or intermediate: when it expired
 * @param enroll with {@code noCertificate} on an issued cluster: the user enrolls instead
 * @param maxMessageBytes with a message too large: the largest the cluster takes
 * @param smtpReply with {@code smtpFailed}: the mail server's reply
 * @param extension with {@code rejected} (or {@code retry}) from a cluster extension: its name
 * @param extensionCode with {@code rejected} from an extension: the extension's own code
 * @param extensionText with {@code rejected} from an extension: the extension's own text
 * @param row with {@code denied} on an ACL change: the index of the first row outside the user's
 *     scope
 * @param op with {@code row}: that row's operation ({@code grant}, {@code revoke}, ...)
 * @param principal with {@code row}: that row's principal pattern
 * @param topic with {@code row}: that row's topic pattern
 * @param group with {@code retry} after a leader transfer that did not finish: the group
 * @param leader with {@code group}: the node that leads it now, null when none is known
 * @param node with {@code nodeHoldsMemberList}: the node's address
 * @param topicId with {@code goneAfterCreate}: the id the topic was created with
 */
@Schema(name = "Problem", description = "An RFC 9457 problem detail with the UI's own fields.")
public record ProblemResponse(
    @Nullable String type,
    String title,
    int status,
    @Nullable String detail,
    @Nullable String instance,
    @Schema(description = "Why, lower camel case.", example = "staleVersion")
        @Nullable String reason,
    @Nullable Boolean retryable,
    @Nullable String code,
    @Nullable Boolean rightsChanged,
    @Nullable List<String> unlockWith,
    @Nullable Long version,
    @Nullable TopicAlterResponse impact,
    @Nullable String notAfter,
    @Nullable Boolean enroll,
    @Nullable Integer maxMessageBytes,
    @Nullable String smtpReply,
    @Nullable String extension,
    @Nullable Integer extensionCode,
    @Nullable String extensionText,
    @Nullable Integer row,
    @Nullable String op,
    @Nullable String principal,
    @Nullable String topic,
    @Nullable String group,
    @Nullable Integer leader,
    @Nullable String node,
    @Nullable Long topicId) {}
