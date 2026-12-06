package com.ratchetrelay.ui.connect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.client.exception.ChangePendingException;
import com.ratchetrelay.client.exception.ConnectionException;
import com.ratchetrelay.client.exception.CreatedButNotReadException;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ExtensionCommandException;
import com.ratchetrelay.client.exception.LeaderTransferFailedException;
import com.ratchetrelay.client.exception.ListChangedException;
import com.ratchetrelay.client.exception.NodeHoldsMemberListException;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.client.exception.RejectedException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.client.exception.TlsException;
import com.ratchetrelay.client.exception.TransactionLostException;
import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.api.RefusedException.Reason;
import java.net.SocketTimeoutException;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Every server code and every SDK exception class to its reason (u4.md section 2). */
public class ClusterErrorsTest {

    /** Put in every SDK message: it must never reach a problem's detail. */
    private static final String MARKER = "orders.secret-topic@n2.example:7443";

    /** The table of u4.md section 2, written out by hand: a new code fails the build first. */
    public static Map<ErrorCode, Reason> expected() {
        Map<ErrorCode, Reason> m = new EnumMap<>(ErrorCode.class);
        m.put(ErrorCode.DENIED, Reason.DENIED);

        for (ErrorCode c :
                new ErrorCode[] {
                    ErrorCode.UNKNOWN_TOPIC,
                    ErrorCode.TOPIC_DELETED,
                    ErrorCode.NOT_FOUND,
                    ErrorCode.TXN_UNKNOWN,
                    ErrorCode.NOT_MEMBER,
                    ErrorCode.UNKNOWN_SUBSCRIPTION
                }) {
            m.put(c, Reason.NOT_FOUND);
        }

        m.put(ErrorCode.ACL_VERSION, Reason.STALE_VERSION);
        m.put(ErrorCode.TOPIC_VERSION, Reason.STALE_VERSION);

        for (ErrorCode c :
                new ErrorCode[] {
                    ErrorCode.TOPIC_EXISTS,
                    ErrorCode.GROUP_EXISTS,
                    ErrorCode.MEMBER_EXISTS,
                    ErrorCode.MEMBER_ID_CONFLICT,
                    ErrorCode.CONFLICT,
                    ErrorCode.TXN_COMMITTED,
                    ErrorCode.TXN_ABORTED,
                    ErrorCode.NOT_FORMING,
                    ErrorCode.MIN_VOTERS_FLOOR,
                    ErrorCode.MIN_VOTERS_ABOVE,
                    ErrorCode.NOT_VOTER,
                    ErrorCode.NO_CANDIDATE,
                    ErrorCode.CONFIRM_REQUIRED,
                    ErrorCode.CURSOR_BEHIND_RETENTION,
                    ErrorCode.SELF_NOT_IN_LIST,
                    ErrorCode.FOUND_MISMATCH
                }) {
            m.put(c, Reason.CONFLICT);
        }

        for (ErrorCode c :
                new ErrorCode[] {
                    ErrorCode.NO_LEADER,
                    ErrorCode.BUSY,
                    ErrorCode.NOT_ACCEPTING,
                    ErrorCode.NOT_CAUGHT_UP,
                    ErrorCode.MEMBER_IS_LEADER,
                    ErrorCode.FORMING,
                    ErrorCode.TOO_MANY_CONNECTIONS
                }) {
            m.put(c, Reason.RETRY);
        }

        for (ErrorCode c :
                new ErrorCode[] {
                    ErrorCode.BAD_REQUEST,
                    ErrorCode.LIMIT,
                    ErrorCode.MESSAGE_TOO_LARGE,
                    ErrorCode.TXN_TOO_LARGE,
                    ErrorCode.TXN_GROUPS,
                    ErrorCode.EXT_UNKNOWN_OP
                }) {
            m.put(c, Reason.INVALID);
        }

        for (ErrorCode c :
                new ErrorCode[] {
                    ErrorCode.INTERNAL,
                    ErrorCode.EXT_MISSING,
                    ErrorCode.EXT_FAILED,
                    ErrorCode.UNKNOWN
                }) {
            m.put(c, Reason.SERVER_ERROR);
        }

        return m;
    }

    @Test
    void everyServerCode() {
        Map<ErrorCode, Reason> expected = expected();
        assertEquals(ErrorCode.values().length, expected.size(), "the table covers every code");

        for (ErrorCode c : ErrorCode.values()) {
            RefusedException r = ClusterErrors.map(new ServerException(c, 1, MARKER), 1, 2);
            assertEquals(expected.get(c), r.reason(), c.name());
            assertEquals(c.name(), r.properties().get("code"), c.name());
            assertEquals(
                    expected.get(c) == Reason.RETRY, r.properties().get("retryable"), c.name());
            assertFalse(r.getMessage().contains(MARKER), c.name());
        }
    }

    @Test
    void aLeaderOfAGroupIsMovedFirst() {
        RefusedException r =
                ClusterErrors.map(new ServerException(ErrorCode.MEMBER_IS_LEADER, 1, MARKER), 1, 2);
        assertEquals(Reason.RETRY, r.reason());
        assertTrue(r.getMessage().contains("transfer"), r.getMessage());
    }

    @Test
    void everyExceptionClass() {
        check(new StaleVersionException(MARKER), Reason.STALE_VERSION, false);
        check(new ListChangedException(MARKER), Reason.RETRY, true);
        check(new TransactionLostException(MARKER), Reason.RETRY, true);
        RefusedException lost =
                check(
                        new LeaderTransferFailedException(MARKER, "default", null),
                        Reason.RETRY,
                        true);
        assertEquals("default", lost.properties().get("group"));
        assertTrue(lost.properties().containsKey("leader"), "null when the SDK does not know");
        assertNull(lost.properties().get("leader"));
        check(new ChangePendingException(MARKER), Reason.SERVER_ERROR, false);

        RefusedException holds =
                check(
                        new NodeHoldsMemberListException(
                                MARKER, NodeAddress.parse("n2.example:7443"), null),
                        Reason.NODE_HOLDS_MEMBER_LIST,
                        false);
        assertEquals("n2.example:7443", holds.properties().get("node"));

        RefusedException gone =
                check(
                        new CreatedButNotReadException("orders", 7, MARKER),
                        Reason.GONE_AFTER_CREATE,
                        false);
        assertEquals(7L, gone.properties().get("topicId"));

        RefusedException rejected =
                check(
                        new RejectedException("protobuf", 3, "no schema", MARKER),
                        Reason.REJECTED,
                        false);
        assertEquals("protobuf", rejected.properties().get("extension"));
        assertEquals(3L, rejected.properties().get("extensionCode"));
        assertEquals("no schema", rejected.properties().get("extensionText"));
        assertNull(rejected.properties().get("code"), "no server code");

        check(
                new ExtensionCommandException("protobuf", "show", 4, "busy", true, MARKER),
                Reason.RETRY,
                true);
        check(
                new ExtensionCommandException("protobuf", "show", 4, "no", false, MARKER),
                Reason.REJECTED,
                false);

        check(new TlsException(MARKER), Reason.TLS_REFUSED, false);
        check(new ConnectionException(MARKER), Reason.CONNECTION_FAILED, true);
        check(
                new ConnectionException(MARKER, new SocketTimeoutException(MARKER)),
                Reason.TIMEOUT,
                true);
    }

    @Test
    void theClientsOwnRefusal() {
        RefusedException r = ClusterErrors.invalid(new IllegalArgumentException(MARKER), 1, 2);
        assertEquals(Reason.INVALID, r.reason());
        assertFalse(r.getMessage().contains(MARKER));
        assertEquals(false, r.properties().get("retryable"));
    }

    private static RefusedException check(RatchetException e, Reason reason, boolean retryable) {
        RefusedException r = ClusterErrors.map(e, 1, 2);
        assertEquals(reason, r.reason(), e.getClass().getSimpleName());
        assertEquals(retryable, r.properties().get("retryable"), e.getClass().getSimpleName());
        assertFalse(r.getMessage().contains(MARKER), e.getClass().getSimpleName());
        return r;
    }
}
