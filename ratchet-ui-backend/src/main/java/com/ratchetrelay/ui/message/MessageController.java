package com.ratchetrelay.ui.message;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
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
public class MessageController {

    /** The base64 form of 1 MiB, and 64 KiB for the rest of the body. */
    static final int MAX_BODY_BYTES = 4 * ((1024 * 1024 + 2) / 3) + 64 * 1024;

    private final Messages messages;
    private final JsonMapper json;

    MessageController(Messages messages, JsonMapper json) {
        this.messages = messages;
        this.json = json;
    }

    @PostMapping("/api/clusters/{id}/topics/{name}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    PublishResponse publish(
            @PathVariable long id, @PathVariable String name, HttpServletRequest request) {
        PublishRequest body = body(request);
        PublishedView p =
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
                    RefusedException.Reason.INVALID,
                    "the body is larger than " + MAX_BODY_BYTES + " bytes");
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
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }

    /**
     * One message to publish.
     *
     * @param id its id, a UUID; null or empty for a new one
     * @param value the value, as the encoding says
     * @param encoding utf8 (the default) or base64
     */
    record PublishRequest(String id, String value, String encoding) {

        /** Never shows the value. */
        @Override
        public String toString() {
            return "PublishRequest{" + id + ", " + encoding + "}";
        }
    }

    /**
     * The message published.
     *
     * @param messageId its id
     * @param result PUBLISHED (an id committed before is dropped at the commit without a word)
     */
    record PublishResponse(String messageId, String result) {}
}
