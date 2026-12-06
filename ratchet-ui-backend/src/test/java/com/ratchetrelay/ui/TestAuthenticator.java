package com.ratchetrelay.ui;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.JsonNode;

/**
 * A passkey authenticator and browser in one, for tests: it answers WebAuthn options (the JSON the
 * UI sends) with what {@code PublicKeyCredential.toJSON()} gives. EC P-256 credentials, {@code
 * none} attestation, discoverable. Its PRF is CTAP2 {@code hmac-secret} as a browser presents it:
 * HMAC-SHA-256 under a per-credential secret (one with user verification, another without) over
 * SHA-256("WebAuthn PRF" || 0 || salt). Switches make it an authenticator without PRF, one that
 * skips user verification, or one that sends a wrong PRF output.
 */
public final class TestAuthenticator {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder D64 = Base64.getUrlDecoder();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String origin;
    private final Map<String, Credential> credentials = new LinkedHashMap<>();
    private boolean prf = true;
    private boolean userVerification = true;
    private boolean wrongPrf;

    /**
     * @param origin the origin the "browser" is at: the UI's public URL
     */
    public TestAuthenticator(String origin) {
        this.origin = origin;
    }

    /**
     * Whether it has the PRF extension.
     *
     * @param value true by default
     * @return this
     */
    public TestAuthenticator prf(boolean value) {
        this.prf = value;
        return this;
    }

    /**
     * Whether it does user verification.
     *
     * @param value true by default
     * @return this
     */
    public TestAuthenticator userVerification(boolean value) {
        this.userVerification = value;
        return this;
    }

    /**
     * Whether it sends a wrong PRF output (random bytes).
     *
     * @param value false by default
     * @return this
     */
    public TestAuthenticator wrongPrf(boolean value) {
        this.wrongPrf = value;
        return this;
    }

    /**
     * @return the ids of the credentials made, oldest first (base64url)
     */
    public List<String> credentialIds() {
        return new ArrayList<>(credentials.keySet());
    }

    /**
     * {@code navigator.credentials.create()}.
     *
     * @param options the {@code publicKey} options the UI sent
     * @return the credential, JSON
     */
    public String create(JsonNode options) {
        try {
            String rpId = options.get("rp").get("id").asString();
            byte[] userHandle = D64.decode(options.get("user").get("id").asString());
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair keys = g.generateKeyPair();
            byte[] id = random(16);
            Credential c = new Credential(id, keys, userHandle, rpId, random(32), random(32));
            credentials.put(B64.encodeToString(id), c);
            ByteArrayOutputStream authData = new ByteArrayOutputStream();
            authData.write(sha256(rpId.getBytes(StandardCharsets.UTF_8)));
            authData.write(0x01 | (userVerification ? 0x04 : 0) | 0x40);
            authData.write(new byte[4]);
            authData.write(new byte[16]);
            authData.write(id.length >> 8);
            authData.write(id.length);
            authData.write(id);
            authData.write(coseKey((ECPublicKey) keys.getPublic()));
            ByteArrayOutputStream att = new ByteArrayOutputStream();
            att.write(0xA3);
            text(att, "fmt");
            text(att, "none");
            text(att, "attStmt");
            att.write(0xA0);
            text(att, "authData");
            bytes(att, authData.toByteArray());
            String clientData = clientData("webauthn.create", options.get("challenge").asString());
            String ext =
                    prf
                            ? "{\"credProps\":{\"rk\":true},\"prf\":{\"enabled\":true}}"
                            : "{\"credProps\":{\"rk\":true}}";
            return "{\"id\":\""
                    + B64.encodeToString(id)
                    + "\",\"rawId\":\""
                    + B64.encodeToString(id)
                    + "\",\"type\":\"public-key\",\"authenticatorAttachment\":\"cross-platform\",\"response\":{"
                    + "\"clientDataJSON\":\""
                    + B64.encodeToString(clientData.getBytes(StandardCharsets.UTF_8))
                    + "\",\"attestationObject\":\""
                    + B64.encodeToString(att.toByteArray())
                    + "\",\"transports\":[\"usb\"]},\"clientExtensionResults\":"
                    + ext
                    + "}";
        } catch (java.io.IOException | GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * {@code navigator.credentials.get()} with the first credential the options allow (any of this
     * authenticator's for an empty list).
     *
     * @param options the {@code publicKey} options the UI sent
     * @return the assertion and the PRF output
     */
    public Assertion get(JsonNode options) {
        JsonNode allow = options.get("allowCredentials");

        if (allow != null && !allow.isEmpty()) {
            for (JsonNode d : allow) {
                Credential c = credentials.get(d.get("id").asString());

                if (c != null) {
                    return get(options, c);
                }
            }

            throw new IllegalStateException("no allowed credential here");
        }

        if (credentials.isEmpty()) {
            throw new IllegalStateException("no credential here");
        }

        return get(options, credentials.values().iterator().next());
    }

    /**
     * {@code navigator.credentials.get()} with a given credential, whatever the options allow.
     *
     * @param options the {@code publicKey} options
     * @param credentialId the credential (base64url)
     * @return the assertion and the PRF output
     */
    public Assertion get(JsonNode options, String credentialId) {
        return get(options, credentials.get(credentialId));
    }

    private Assertion get(JsonNode options, Credential c) {
        try {
            ByteArrayOutputStream authData = new ByteArrayOutputStream();
            authData.write(sha256(c.rpId.getBytes(StandardCharsets.UTF_8)));
            authData.write(0x01 | (userVerification ? 0x04 : 0));
            c.counter++;
            authData.write(
                    new byte[] {
                        (byte) (c.counter >> 24),
                        (byte) (c.counter >> 16),
                        (byte) (c.counter >> 8),
                        (byte) c.counter
                    });
            byte[] data = authData.toByteArray();
            String clientData = clientData("webauthn.get", options.get("challenge").asString());
            byte[] clientBytes = clientData.getBytes(StandardCharsets.UTF_8);
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(c.keys.getPrivate());
            s.update(data);
            s.update(sha256(clientBytes));
            byte[] signature = s.sign();
            String prfOut = null;
            JsonNode ext = options.get("extensions");
            JsonNode eval =
                    ext == null || ext.get("prf") == null ? null : ext.get("prf").get("eval");

            if (prf && eval != null) {
                byte[] salt = D64.decode(eval.get("first").asString());
                byte[] out =
                        wrongPrf ? random(32) : prf(userVerification ? c.prfUv : c.prfNoUv, salt);
                prfOut = B64.encodeToString(out);
            }

            String json =
                    "{\"id\":\""
                            + B64.encodeToString(c.id)
                            + "\",\"rawId\":\""
                            + B64.encodeToString(c.id)
                            + "\",\"type\":\"public-key\",\"authenticatorAttachment\":\"cross-platform\",\"response\":{"
                            + "\"clientDataJSON\":\""
                            + B64.encodeToString(clientBytes)
                            + "\",\"authenticatorData\":\""
                            + B64.encodeToString(data)
                            + "\",\"signature\":\""
                            + B64.encodeToString(signature)
                            + "\",\"userHandle\":\""
                            + B64.encodeToString(c.userHandle)
                            + "\"},\"clientExtensionResults\":"
                            + (prfOut == null
                                    ? "{}"
                                    : "{\"prf\":{\"results\":{\"first\":\"" + prfOut + "\"}}}")
                            + "}";
            return new Assertion(json, prfOut);
        } catch (java.io.IOException | GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String clientData(String type, String challenge) {
        return "{\"type\":\""
                + type
                + "\",\"challenge\":\""
                + challenge
                + "\",\"origin\":\""
                + origin
                + "\",\"crossOrigin\":false}";
    }

    private static byte[] prf(byte[] secret, byte[] salt) throws GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update("WebAuthn PRF".getBytes(StandardCharsets.US_ASCII));
        d.update((byte) 0);
        d.update(salt);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        return mac.doFinal(d.digest());
    }

    private static byte[] coseKey(ECPublicKey key) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xA5);
        out.write(0x01);
        out.write(0x02);
        out.write(0x03);
        out.write(0x26);
        out.write(0x20);
        out.write(0x01);
        out.write(0x21);
        bytes(out, coordinate(key.getW().getAffineX()));
        out.write(0x22);
        bytes(out, coordinate(key.getW().getAffineY()));
        return out.toByteArray();
    }

    private static byte[] coordinate(BigInteger v) {
        byte[] raw = v.toByteArray();
        byte[] out = new byte[32];
        int n = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - n, out, 32 - n, n);
        return out;
    }

    private static void text(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        head(out, 0x60, b.length);
        out.writeBytes(b);
    }

    private static void bytes(ByteArrayOutputStream out, byte[] b) {
        head(out, 0x40, b.length);
        out.writeBytes(b);
    }

    private static void head(ByteArrayOutputStream out, int major, int length) {
        if (length < 24) {
            out.write(major | length);
        } else if (length < 256) {
            out.write(major | 24);
            out.write(length);
        } else {
            out.write(major | 25);
            out.write(length >> 8);
            out.write(length);
        }
    }

    private static byte[] sha256(byte[] b) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(b);
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    /** What {@code get()} gave: the assertion (JSON) and the PRF output (base64url, or null). */
    public static final class Assertion {

        private final String credential;
        private final String prf;

        private Assertion(String credential, String prf) {
            this.credential = credential;
            this.prf = prf;
        }

        /**
         * @return the assertion, JSON
         */
        public String credential() {
            return credential;
        }

        /**
         * @return the PRF output, base64url, or null
         */
        public String prf() {
            return prf;
        }
    }

    private static final class Credential {

        private final byte[] id;
        private final KeyPair keys;
        private final byte[] userHandle;
        private final String rpId;
        private final byte[] prfUv;
        private final byte[] prfNoUv;
        private long counter;

        private Credential(
                byte[] id,
                KeyPair keys,
                byte[] userHandle,
                String rpId,
                byte[] prfUv,
                byte[] prfNoUv) {
            this.id = id;
            this.keys = keys;
            this.userHandle = userHandle;
            this.rpId = rpId;
            this.prfUv = prfUv;
            this.prfNoUv = prfNoUv;
        }
    }
}
