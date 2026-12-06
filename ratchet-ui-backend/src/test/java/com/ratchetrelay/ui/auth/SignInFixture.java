package com.ratchetrelay.ui.auth;

import static com.ratchetrelay.ui.RunningUi.expect;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.store.Database;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The UI with a fake OIDC provider and a fake GitHub, set up through step 7, for sign-in tests. */
final class SignInFixture {

    static final String SECRET = "oidc-client-secret-0123456789";
    static final String GITHUB_SECRET = "github-client-secret-0123456789";

    private SignInFixture() {
    }

    /**
     * Starts the UI with GitHub pointed at the fake.
     *
     * @param data   the data directory
     * @param github the fake GitHub
     * @return the UI
     */
    static RunningUi start(Path data, FakeGitHub github) {
        Map<String, String> properties = new HashMap<>(github.properties());
        return RunningUi.start(data, properties);
    }

    /**
     * Steps 2 to 7 from the default browser's setup session: public URL = the UI's own address, SQLite,
     * key file; methods {@code corp} (OIDC), {@code github} and {@code local}; registration; recovery.
     *
     * @param ui      the UI
     * @param idp     the fake OIDC provider
     * @param github  the fake GitHub
     * @param mode    open or approval
     * @param domains the allowed domains
     */
    static void setupThroughRecovery(RunningUi ui, FakeOidcProvider idp, FakeGitHub github, String mode,
                                     List<String> domains) {
        idp.client("ratchet-ui", SECRET);
        github.client("gh-ui", GITHUB_SECRET);
        ui.setupThroughMasterKey(ui.baseUrl());
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"oidc\",\"slug\":\"corp\",\"name\":\"Corp SSO\","
            + "\"issuer\":\"" + idp.issuer() + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\"" + SECRET + "\"}"));
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"github\",\"clientId\":\"gh-ui\","
            + "\"clientSecret\":\"" + GITHUB_SECRET + "\"}"));
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
        StringBuilder list = new StringBuilder();
        for (String d : domains) {
            list.append(list.isEmpty() ? "" : ",").append('"').append(d).append('"');
        }
        expect(200, ui.put("/api/setup/registration", "{\"mode\":\"" + mode + "\",\"allowedDomains\":[" + list
            + "]}"));
        expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
    }

    /**
     * Marks setup finished in the database. Step 9 (the first cluster) comes in U3; until then tests
     * finish setup by hand.
     *
     * @param ui the UI
     */
    static void finishSetup(RunningUi ui) {
        ui.bean(Database.class).jdbc().sql("UPDATE install SET state = 'DONE' WHERE id = 1").update();
    }

    /**
     * Sets a user's state in the database (the admin endpoints come in U2c).
     *
     * @param ui    the UI
     * @param id    the user
     * @param state pending, active or disabled
     */
    static void setState(RunningUi ui, long id, String state) {
        ui.bean(Database.class).jdbc().sql("UPDATE app_user SET state = :state WHERE id = :id")
            .param("state", state).param("id", id).update();
    }
}
