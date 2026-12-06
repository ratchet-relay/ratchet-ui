package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import com.ratchetrelay.ui.store.Database;
import java.util.Base64;
import java.util.List;

/**
 * A UI ready for cluster tests: set up with local accounts only (open registration, mail off), the
 * first account {@code root} with a passphrase (so the default browser's session is unlocked), and
 * setup finished by hand (step 10 comes in U3c). Admins are named through {@link TestUiAdmins}
 * until then.
 */
public final class ClusterFixture {

    /** Every local account's password here. */
    public static final String PASSWORD = "correct horse battery";

    private ClusterFixture() {}

    /**
     * Sets up the UI; the default browser is {@code root}, signed in and unlocked.
     *
     * @param ui the UI
     * @return root's user id
     */
    public static long setUp(RunningUi ui) {
        ui.setupThroughMasterKey(ui.baseUrl());
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
        expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\",\"allowedDomains\":[]}"));
        expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
        expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
        expect(201, ui.post("/api/setup/first-account", account("root")));
        expect(204, ui.put("/api/session/passphrase", passphrase(RunningUi.PASSPHRASE)));
        ui.bean(Database.class)
                .jdbc()
                .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                .update();
        return expect(200, ui.get("/api/session")).json().get("id").asLong();
    }

    /**
     * Registers a local user in a fresh browser and sets their passphrase (the session is then
     * unlocked).
     *
     * @param ui the UI
     * @param name the user name
     * @return the user's browser
     */
    public static RunningUi.Browser user(RunningUi ui, String name) {
        RunningUi.Browser b = ui.freshClient();
        expect(201, b.post("/api/auth/register", account(name)));

        if (b.get("/api/session").status() != 200) {
            expect(200, b.post("/api/auth/login", account(name)));
        }

        expect(204, b.put("/api/session/passphrase", passphrase(RunningUi.PASSPHRASE)));
        return b;
    }

    /**
     * @param b the browser
     * @return its user's id
     */
    public static long id(RunningUi.Browser b) {
        return expect(200, b.get("/api/session")).json().get("id").asLong();
    }

    /**
     * A cluster body for {@code POST /api/clusters}, with a PEM certificate.
     *
     * @param name the name
     * @param nodes the nodes
     * @param serverCa the server CA, PEM
     * @param identity the server identity, or null
     * @param certPem the certificate chain, PEM
     * @param keyPem the key, PEM
     * @return the JSON
     */
    public static String clusterBody(
            String name,
            List<String> nodes,
            String serverCa,
            String identity,
            String certPem,
            String keyPem) {
        return "{\"name\":"
                + json(name)
                + ",\"mode\":\"uploaded\",\"nodes\":"
                + array(nodes)
                + ",\"serverCa\":"
                + json(serverCa)
                + (identity == null ? "" : ",\"serverIdentity\":" + json(identity))
                + ",\"certificate\":"
                + pemBody(certPem, keyPem)
                + "}";
    }

    /**
     * A cluster body for {@code PUT /api/clusters/{id}}.
     *
     * @param name the name
     * @param nodes the nodes
     * @param serverCa the server CA, PEM
     * @return the JSON
     */
    public static String changeBody(String name, List<String> nodes, String serverCa) {
        return "{\"name\":"
                + json(name)
                + ",\"nodes\":"
                + array(nodes)
                + ",\"serverCa\":"
                + json(serverCa)
                + "}";
    }

    /**
     * @param certPem the chain, PEM
     * @param keyPem the key, PEM
     * @return a PEM certificate body
     */
    public static String pemBody(String certPem, String keyPem) {
        return "{\"format\":\"pem\",\"certificate\":"
                + json(certPem)
                + ",\"privateKey\":"
                + json(keyPem)
                + "}";
    }

    /**
     * @param p12 the PKCS#12 bytes
     * @param password its password
     * @return a PKCS#12 certificate body
     */
    public static String pkcs12Body(byte[] p12, String password) {
        return "{\"format\":\"pkcs12\",\"pkcs12\":\""
                + Base64.getEncoder().encodeToString(p12)
                + "\",\"password\":"
                + json(password)
                + "}";
    }

    /**
     * @param value text
     * @return it as a JSON string
     */
    public static String json(String value) {
        StringBuilder out = new StringBuilder("\"");

        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                default -> out.append(c);
            }
        }

        return out.append('"').toString();
    }

    private static String array(List<String> values) {
        StringBuilder out = new StringBuilder("[");

        for (String v : values) {
            out.append(out.length() == 1 ? "" : ",").append(json(v));
        }

        return out.append(']').toString();
    }

    private static String account(String name) {
        return "{\"userName\":\"" + name + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    private static String passphrase(String value) {
        return "{\"passphrase\":\"" + value + "\"}";
    }
}
