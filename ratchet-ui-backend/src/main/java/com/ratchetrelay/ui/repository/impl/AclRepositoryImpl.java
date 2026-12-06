package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.AclRule;
import com.ratchetrelay.client.admin.AclTable;
import com.ratchetrelay.client.admin.Acls;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.ui.model.acl.AclEdit;
import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import com.ratchetrelay.ui.model.acl.AclRuleSet;
import com.ratchetrelay.ui.repository.AclRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The {@link AclRepository} over the SDK's {@code admin().acls()}. */
public final class AclRepositoryImpl implements AclRepository {

    @Override
    public AclRuleSet list(RatchetClient client) {
        return view(client.admin().acls().list());
    }

    @Override
    public AclRuleSet list(RatchetClient client, String principal) {
        return view(client.admin().acls().list(principal));
    }

    /**
     * @param table the SDK's table
     * @return it as a UI value; actions in lower case, in the SDK's order
     */
    @Override
    public long change(RatchetClient client, AclEdit edit) {
        Acls acls = client.admin().acls();
        AclTable table = acls.list();

        if (table.version() != edit.version()) {
            throw new StaleVersionException(
                    "ACL table version " + table.version() + ", not " + edit.version());
        }

        AclChange change = AclChange.from(table);

        for (AclEdit.Row row : edit.rows()) {
            change =
                    switch (row.op()) {
                        case GRANT -> change.grant(row.principal(), row.topic(), actions(row));
                        case REVOKE -> change.revoke(row.principal(), row.topic(), actions(row));
                        case REMOVE_PRINCIPAL -> change.removePrincipal(row.principal());
                    };
        }

        return acls.change(change);
    }

    private static AclAction[] actions(AclEdit.Row row) {
        List<AclAction> out = new ArrayList<>();

        for (String a : row.actions()) {
            out.add(AclAction.valueOf(a.toUpperCase(Locale.ROOT)));
        }

        return out.toArray(new AclAction[0]);
    }

    static AclRuleSet view(AclTable table) {
        List<AclRuleEntry> rules = new ArrayList<>();

        for (AclRule r : table.rules()) {
            List<String> actions = new ArrayList<>();

            for (AclAction a : AclAction.values()) {
                if (r.actions().contains(a)) {
                    actions.add(a.name().toLowerCase(Locale.ROOT));
                }
            }

            rules.add(new AclRuleEntry(r.principalPattern(), r.topicPattern(), actions));
        }

        return new AclRuleSet(table.version(), rules);
    }
}
