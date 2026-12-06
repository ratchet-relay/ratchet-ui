package com.ratchetrelay.ui.rights;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclRule;
import com.ratchetrelay.client.admin.AclTable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The {@link AclGateway} over the SDK's {@code admin().acls()}. */
public final class SdkAclGateway implements AclGateway {

    @Override
    public AclTableView list(RatchetClient client) {
        return view(client.admin().acls().list());
    }

    @Override
    public AclTableView list(RatchetClient client, String principal) {
        return view(client.admin().acls().list(principal));
    }

    /**
     * @param table the SDK's table
     * @return it as a UI value; actions in lower case, in the SDK's order
     */
    static AclTableView view(AclTable table) {
        List<RuleView> rules = new ArrayList<>();

        for (AclRule r : table.rules()) {
            List<String> actions = new ArrayList<>();

            for (AclAction a : AclAction.values()) {
                if (r.actions().contains(a)) {
                    actions.add(a.name().toLowerCase(Locale.ROOT));
                }
            }

            rules.add(new RuleView(r.principalPattern(), r.topicPattern(), actions));
        }

        return new AclTableView(table.version(), rules);
    }
}
