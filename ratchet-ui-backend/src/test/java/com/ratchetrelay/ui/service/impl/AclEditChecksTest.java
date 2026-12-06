package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.AclEdit;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The checks of an ACL change before anything is sent (u4.md section 4.5). */
public class AclEditChecksTest {

    private static final String BOB = "spiffe://example.org/svc/bob";

    private static void refused(AclEdit edit) {
        RefusedException e =
                assertThrows(RefusedException.class, () -> AclServiceImpl.checked(edit));
        assertEquals(RefusedException.Reason.INVALID, e.reason());
    }

    @Test
    void sixtyFourRowsAtMost() {
        AclEdit.Builder b = AclEdit.builder(1);

        for (int i = 0; i < AclEdit.MAX_ROWS; i++) {
            b.removePrincipal(BOB + i);
        }

        assertEquals(AclEdit.MAX_ROWS, AclServiceImpl.checked(b.build()).rows().size());
        b.removePrincipal(BOB + "x");
        refused(b.build());
        refused(AclEdit.builder(1).build());
    }

    @Test
    void actionsAreSpelledOutInTheServersOrder() {
        AclEdit checked =
                AclServiceImpl.checked(
                        AclEdit.builder(1)
                                .grant(BOB, "orders.*", List.of("CONSUME", "publish", "consume"))
                                .revoke(BOB, "billing", List.of("all", "admin"))
                                .build());
        assertEquals(List.of("publish", "consume"), checked.rows().get(0).actions());
        assertEquals(
                List.of("publish", "consume", "admin", "monitor"), checked.rows().get(1).actions());
        assertEquals(1, checked.version());
    }

    @Test
    void patternsAndActionsAreChecked() {
        refused(AclEdit.builder(1).grant(BOB, "orders.*", List.of()).build());
        refused(AclEdit.builder(1).grant(BOB, "orders.*", List.of("read")).build());
        refused(AclEdit.builder(1).grant(BOB, "", List.of("consume")).build());
        refused(AclEdit.builder(1).grant(BOB, "or*ders", List.of("consume")).build());
        refused(AclEdit.builder(1).grant("", "orders", List.of("consume")).build());
        refused(AclEdit.builder(1).revoke("spiffe://*/x", "orders", List.of("consume")).build());
        refused(AclEdit.builder(1).removePrincipal("").build());
        assertEquals(
                1,
                AclServiceImpl.checked(
                                AclEdit.builder(1)
                                        .removePrincipal("spiffe://example.org/*")
                                        .build())
                        .rows()
                        .size());
    }
}
