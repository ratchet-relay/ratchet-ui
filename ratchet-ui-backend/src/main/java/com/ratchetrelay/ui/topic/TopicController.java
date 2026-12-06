package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.rights.Rights;
import com.ratchetrelay.ui.rights.RightsService;
import com.ratchetrelay.ui.rights.TopicCan;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/topics}, {@code /topics/{name}} and {@code /topics/{name}/sample}.
 * Each topic carries what the user's rules allow on it ({@code can}), from the cached rights, so
 * the browser needs no pattern code. Not audited (views).
 */
@RestController
public class TopicController {

    private final Topics topics;
    private final RightsService rights;

    TopicController(Topics topics, RightsService rights) {
        this.topics = topics;
        this.rights = rights;
    }

    @GetMapping("/api/clusters/{id}/topics")
    TopicsResponse list(
            @PathVariable long id,
            @RequestParam(required = false) String pattern,
            HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        List<TopicView> found = topics.list(userId, sessionId, id, pattern);
        Rights own = rights.me(userId, sessionId, id, false);
        List<TopicResponse> out = new ArrayList<>();

        for (TopicView t : found) {
            out.add(TopicResponse.of(t, own.canOn(t.name())));
        }

        return new TopicsResponse(out);
    }

    @GetMapping("/api/clusters/{id}/topics/{name}")
    TopicResponse get(
            @PathVariable long id, @PathVariable String name, HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        TopicView t = topics.get(userId, sessionId, id, name);
        return TopicResponse.of(t, rights.me(userId, sessionId, id, false).canOn(t.name()));
    }

    /** 204 when the topic holds no message. */
    @GetMapping("/api/clusters/{id}/topics/{name}/sample")
    ResponseEntity<SampleResponse> sample(
            @PathVariable long id,
            @PathVariable String name,
            @RequestParam(defaultValue = "" + Topics.DEFAULT_SAMPLE_BYTES) int budgetBytes,
            HttpServletRequest request) {
        Optional<SampleView> sample =
                topics.sample(userId(), request.getSession().getId(), id, name, budgetBytes);

        if (sample.isEmpty()) {
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.ok(SampleResponse.of(sample.get()));
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }

    /**
     * The value as text when it is valid UTF-8 with no control characters but tab, line feed and
     * carriage return; else null.
     */
    static String asText(byte[] value) {
        String decoded;

        try {
            decoded =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(value))
                            .toString();
        } catch (CharacterCodingException e) {
            return null;
        }

        for (int i = 0; i < decoded.length(); i++) {
            char c = decoded.charAt(i);

            if (Character.isISOControl(c) && c != '\t' && c != '\n' && c != '\r') {
                return null;
            }
        }

        return decoded;
    }

    /**
     * The topic list.
     *
     * @param topics the topics the user may see
     */
    record TopicsResponse(List<TopicResponse> topics) {}

    /**
     * What the user's rules allow on a topic.
     *
     * @param admin alter, drop, extensions
     * @param publish publish to it
     * @param consume consume it, sample it
     */
    record CanResponse(boolean admin, boolean publish, boolean consume) {}

    /**
     * One topic.
     *
     * @param name its name
     * @param id its id
     * @param group its data group
     * @param partitions how many partitions
     * @param maxMessageBytes the largest message
     * @param segmentBytes the segment size
     * @param retentionMs the retention in milliseconds; null for the server's default, -1 for
     *     forever
     * @param messageCount how many messages it holds
     * @param encrypted whether it is encrypted at rest
     * @param settingsVersion the settings' version
     * @param extensionVersion the extensions' version
     * @param extensions the extensions enabled
     * @param can what the user's rules allow on it
     */
    record TopicResponse(
            String name,
            long id,
            String group,
            int partitions,
            long maxMessageBytes,
            long segmentBytes,
            Long retentionMs,
            long messageCount,
            boolean encrypted,
            long settingsVersion,
            long extensionVersion,
            List<String> extensions,
            CanResponse can) {

        static TopicResponse of(TopicView t, TopicCan can) {
            Long retentionMs;

            if (t.retainForever()) {
                retentionMs = -1L;
            } else {
                retentionMs = t.retention().map(d -> d.toMillis()).orElse(null);
            }

            return new TopicResponse(
                    t.name(),
                    t.id(),
                    t.group(),
                    t.partitions(),
                    t.maxMessageBytes(),
                    t.segmentBytes(),
                    retentionMs,
                    t.messageCount(),
                    t.encrypted(),
                    t.settingsVersion(),
                    t.extensionVersion(),
                    t.extensions(),
                    new CanResponse(can.admin(), can.publish(), can.consume()));
        }
    }

    /**
     * One message of a topic.
     *
     * @param sequence its sequence
     * @param commitTime when it was committed
     * @param messageId its id
     * @param valueSize the value's size in bytes
     * @param schemaVersion the schema version, 0 for none
     * @param value the value in base64, null when it did not fit the budget
     * @param text the value as text when it is plain UTF-8, else null
     */
    record SampleResponse(
            long sequence,
            Instant commitTime,
            String messageId,
            long valueSize,
            long schemaVersion,
            String value,
            String text) {

        static SampleResponse of(SampleView s) {
            byte[] value = s.value().orElse(null);
            return new SampleResponse(
                    s.sequence(),
                    s.commitTime(),
                    s.messageId(),
                    s.valueSize(),
                    s.schemaVersion(),
                    value == null ? null : Base64.getEncoder().encodeToString(value),
                    value == null ? null : asText(value));
        }

        /** Never shows the value. */
        @Override
        public String toString() {
            return "SampleResponse{sequence " + sequence + ", " + valueSize + " bytes}";
        }
    }
}
