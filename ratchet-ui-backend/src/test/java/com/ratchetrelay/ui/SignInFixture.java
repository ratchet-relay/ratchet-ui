package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The UI with a fake OIDC provider and a fake GitHub, set up up to the first account, for sign-in
 * tests.
 */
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
     * The wizard up to the first account from the default browser's setup session: public URL = the
     * UI's own address, the master key's copy confirmed; the authentication step through its routes
     * (methods {@code corp} (OIDC), {@code github} and {@code local}, the allowed domains); then
     * the registration mode, no recovery clearing and mail off, stored through their services (in
     * the wizard they come after the first account since R5a), so a test signs in the first account
     * next and finds the rest decided.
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
        ui.bean(MailSetupService.class).turnOff();
    }

    /**
     * As {@link #setupThroughMail}, with mail not decided.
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
        setupThroughAuthentication(ui, idp, github, domains);
        ui.bean(RegistrationSettingService.class).set(RegistrationMode.fromId(mode), null);
        ui.bean(RecoverySettingService.class).setClearAdminsByDefault(false);
    }

    /**
     * The wizard through the authentication step: the public URL, the master key, methods {@code
     * corp} (OIDC), {@code github} and {@code local}, and the allowed domains.
     *
     * @param ui the UI
     * @param idp the fake OIDC provider
     * @param github the fake GitHub
     * @param domains the allowed domains
     */
    public static void setupThroughAuthentication(
            RunningUi ui, FakeOidcProvider idp, FakeGitHub github, List<String> domains) {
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

        expect(200, ui.put("/api/setup/authentication", "{\"allowedDomains\":[" + list + "]}"));
    }

    /**
     * Marks setup finished in the database. The cluster step needs a server ({@code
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
