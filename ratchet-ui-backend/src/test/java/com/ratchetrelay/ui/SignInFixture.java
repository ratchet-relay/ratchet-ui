package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import com.ratchetrelay.ui.config.Database;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The UI with a fake OIDC provider and a fake GitHub, set up through step 8, for sign-in tests. */
public final class SignInFixture {

    public static final String SECRET = "oidc-client-secret-0123456789";
    static final String GITHUB_SECRET = "github-client-secret-0123456789";

    private SignInFixture() {}

    /**
     * Starts the UI with GitHub pointed at the fake.
     *
     * @param data the directory that names the installation
     * @param github the fake GitHub
     * @return the UI
     */
    public static RunningUi start(Path data, FakeGitHub github) {
        Map<String, String> properties = new HashMap<>(github.properties());
        return RunningUi.start(data, properties);
    }

    /**
     * Steps 2 to 8 from the default browser's setup session: public URL = the UI's own address, the
     * master key's copy confirmed; methods {@code corp} (OIDC), {@code github} and {@code local};
     * registration; recovery; mail off.
     *
     * @param ui the UI
     * @param idp the fake OIDC provider
     * @param github the fake GitHub
     * @param mode open or approval
     * @param domains the allowed domains
     */
    public static void setupThroughMail(
            RunningUi ui,
            FakeOidcProvider idp,
            FakeGitHub github,
            String mode,
            List<String> domains) {
        setupThroughRecovery(ui, idp, github, mode, domains);
        expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
    }

    /**
     * Steps 2 to 7, as {@link #setupThroughMail} without step 8.
     *
     * @param ui the UI
     * @param idp the fake OIDC provider
     * @param github the fake GitHub
     * @param mode open or approval
     * @param domains the allowed domains
     */
    public static void setupThroughRecovery(
            RunningUi ui,
            FakeOidcProvider idp,
            FakeGitHub github,
            String mode,
            List<String> domains) {
        idp.client("ratchet-ui", SECRET);
        github.client("gh-ui", GITHUB_SECRET);
        ui.setupThroughMasterKey(ui.baseUrl());
        expect(
                201,
                ui.post(
                        "/api/setup/login-methods",
                        "{\"kind\":\"oidc\",\"slug\":\"corp\",\"name\":\"Corp SSO\","
                                + "\"issuer\":\""
                                + idp.issuer()
                                + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\""
                                + SECRET
                                + "\"}"));
        expect(
                201,
                ui.post(
                        "/api/setup/login-methods",
                        "{\"kind\":\"github\",\"clientId\":\"gh-ui\","
                                + "\"clientSecret\":\""
                                + GITHUB_SECRET
                                + "\"}"));
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
        StringBuilder list = new StringBuilder();

        for (String d : domains) {
            list.append(list.isEmpty() ? "" : ",").append('"').append(d).append('"');
        }

        expect(
                200,
                ui.put(
                        "/api/setup/registration",
                        "{\"mode\":\"" + mode + "\",\"allowedDomains\":[" + list + "]}"));
        expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
    }

    /**
     * Marks setup finished in the database. Step 10 needs a server ({@code
     * ClusterFixture.setUpThroughFirstCluster}); tests without one finish setup by hand.
     *
     * @param ui the UI
     */
    public static void finishSetup(RunningUi ui) {
        ui.bean(Database.class)
                .jdbc()
                .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                .update();
    }

    /**
     * Makes the default browser's signed-in user a UI admin (without a server no certificate can
     * prove it).
     *
     * @param ui the UI
     * @return the admin's user id
     */
    public static long makeAdmin(RunningUi ui) {
        long id = expect(200, ui.get("/api/session")).json().get("id").asLong();
        ui.admins().grant(id);
        return id;
    }
}
