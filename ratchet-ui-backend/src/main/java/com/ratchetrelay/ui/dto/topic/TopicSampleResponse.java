package com.ratchetrelay.ui.dto.topic;

import com.ratchetrelay.ui.model.topic.TopicSample;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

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
public record TopicSampleResponse(
        long sequence,
        Instant commitTime,
        String messageId,
        long valueSize,
        long schemaVersion,
        String value,
        String text) {

    public static TopicSampleResponse of(TopicSample s) {
        byte[] value = s.value().orElse(null);
        return new TopicSampleResponse(
                s.sequence(),
                s.commitTime(),
                s.messageId(),
                s.valueSize(),
                s.schemaVersion(),
                value == null ? null : Base64.getEncoder().encodeToString(value),
                value == null ? null : asText(value));
    }

    /**
     * The value as text when it is valid UTF-8 with no control characters but tab, line feed and
     * carriage return; else null.
     */
    private static String asText(byte[] value) {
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

    /** Never shows the value. */
    @Override
    public String toString() {
        return "TopicSampleResponse{sequence " + sequence + ", " + valueSize + " bytes}";
    }
}
