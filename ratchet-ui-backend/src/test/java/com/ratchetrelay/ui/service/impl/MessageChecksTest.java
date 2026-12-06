package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.service.MessageService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The checks of a message to publish and of a transaction id (u4.md sections 4.6 and 4.7). */
public class MessageChecksTest {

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
                MessageServiceImpl.decode(VALUE, MessageService.UTF8));
        String base64 = Base64.getEncoder().encodeToString(new byte[] {0, 1, (byte) 0xff});
        assertArrayEquals(
                new byte[] {0, 1, (byte) 0xff},
                MessageServiceImpl.decode(base64, MessageService.BASE64));
        assertArrayEquals(
                new byte[0], MessageServiceImpl.decode("", MessageService.UTF8), "may be empty");
        refused(() -> MessageServiceImpl.decode(VALUE, MessageService.BASE64));
        refused(() -> MessageServiceImpl.decode(VALUE, "hex"));
        refused(() -> MessageServiceImpl.decode(null, MessageService.UTF8));
    }

    @Test
    void messageIds() {
        UUID given = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
        assertEquals(given, MessageServiceImpl.messageId("0f8fad5b-d9cb-469f-a165-70867728950e"));
        assertEquals(given, MessageServiceImpl.messageId("0F8FAD5B-D9CB-469F-A165-70867728950E"));
        assertNotEquals(MessageServiceImpl.messageId(null), MessageServiceImpl.messageId(""));
        refused(() -> MessageServiceImpl.messageId("0f8fad5b"));
        refused(() -> MessageServiceImpl.messageId("1-1-1-1-1"));
        refused(() -> MessageServiceImpl.messageId("00000000-0000-0000-0000-000000000000"));
    }
}
