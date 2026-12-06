package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import tools.jackson.databind.JsonNode;

/** The browser side of the passkey ceremonies, for the whole-app tests. */
public final class PasskeyFlows {

    private PasskeyFlows() {}

    /**
     * Enrolls a passkey: creation options, the new credential, then the PRF ceremony.
     *
     * @param b the browser, signed in
     * @param a the authenticator
     * @param label the label
     * @return the answer of the last step
     */
    public static RunningUi.Reply enroll(RunningUi.Browser b, TestAuthenticator a, String label) {
        JsonNode options =
                expect(
                                200,
                                b.post(
                                        "/api/session/passkeys/options",
                                        "{\"label\":\"" + label + "\"}"))
                        .json()
                        .get("publicKey");
        String credential = a.create(options);
        JsonNode registered =
                expect(200, b.post("/api/session/passkeys", "{\"credential\":" + credential + "}"))
                        .json();
        TestAuthenticator.Assertion prf = a.get(registered.get("publicKey"));
        return b.post("/api/session/passkeys/" + registered.get("id").asLong() + "/prf", body(prf));
    }

    /**
     * Unlocks with a passkey.
     *
     * @param b the browser, signed in
     * @param a the authenticator
     * @return the answer
     */
    public static RunningUi.Reply unlock(RunningUi.Browser b, TestAuthenticator a) {
        JsonNode options =
                expect(200, b.post("/api/session/unlock/options", "")).json().get("publicKey");
        TestAuthenticator.Assertion got = a.get(options);
        return b.post(
                "/api/session/unlock",
                "{\"method\":\"passkey\",\"credential\":"
                        + got.credential()
                        + ",\"prf\":"
                        + quoted(got.prf())
                        + "}");
    }

    /**
     * Signs in with a passkey.
     *
     * @param b the browser
     * @param a the authenticator
     * @param sendPrf whether the browser passes the PRF output on
     * @return the answer
     */
    public static RunningUi.Reply signIn(
            RunningUi.Browser b, TestAuthenticator a, boolean sendPrf) {
        JsonNode options =
                expect(200, b.post("/api/auth/passkey/options", "")).json().get("publicKey");
        TestAuthenticator.Assertion got = a.get(options);
        return b.post(
                "/api/auth/passkey",
                "{\"credential\":"
                        + got.credential()
                        + ",\"prf\":"
                        + quoted(sendPrf ? got.prf() : null)
                        + "}");
    }

    static String body(TestAuthenticator.Assertion got) {
        return "{\"credential\":" + got.credential() + ",\"prf\":" + quoted(got.prf()) + "}";
    }

    public static String passphrase(String value) {
        return "{\"passphrase\":\"" + value + "\"}";
    }

    private static String quoted(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }
}
