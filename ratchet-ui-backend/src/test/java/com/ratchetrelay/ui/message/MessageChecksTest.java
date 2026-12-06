package com.ratchetrelay.ui.message;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.api.RefusedException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The checks of a message to publish and of a transaction id (u4.md sections 4.6 and 4.7). */
class MessageChecksTest {

    private static final String VALUE = "VALUE-MARKER: an order for ännä";

    private static RefusedException refused(Executable check) {
        RefusedException e = assertThrows(RefusedException.class, check);
        assertEquals(RefusedException.Reason.INVALID, e.reason());
        assertFalse(e.getMessage().contains("VALUE-MARKER"), "never the value");
        return e;
    }

    @Test
    void encodings() {
        assertArrayEquals(
                VALUE.getBytes(StandardCharsets.UTF_8),
                DefaultMessages.decode(VALUE, Messages.UTF8));
        String base64 = Base64.getEncoder().encodeToString(new byte[] {0, 1, (byte) 0xff});
        assertArrayEquals(
                new byte[] {0, 1, (byte) 0xff}, DefaultMessages.decode(base64, Messages.BASE64));
        assertArrayEquals(new byte[0], DefaultMessages.decode("", Messages.UTF8), "may be empty");
        refused(() -> DefaultMessages.decode(VALUE, Messages.BASE64));
        refused(() -> DefaultMessages.decode(VALUE, "hex"));
        refused(() -> DefaultMessages.decode(null, Messages.UTF8));
    }

    @Test
    void messageIds() {
        UUID given = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
        assertEquals(given, DefaultMessages.messageId("0f8fad5b-d9cb-469f-a165-70867728950e"));
        assertEquals(given, DefaultMessages.messageId("0F8FAD5B-D9CB-469F-A165-70867728950E"));
        assertNotEquals(DefaultMessages.messageId(null), DefaultMessages.messageId(""));
        refused(() -> DefaultMessages.messageId("0f8fad5b"));
        refused(() -> DefaultMessages.messageId("1-1-1-1-1"));
        refused(() -> DefaultMessages.messageId("00000000-0000-0000-0000-000000000000"));
    }
}
