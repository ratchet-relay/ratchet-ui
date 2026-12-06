package com.ratchetrelay.ui.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * An OpenID Connect provider in the test JVM, on {@code http://localhost:<port>}: discovery,
 * authorize (signs in {@link #nextUser} at once and redirects back), token (client secret, PKCE),
 * JWKS, ID tokens signed with an RSA key (Nimbus JOSE), user info. Tests can make it lie about its
 * issuer, fail, or refuse the sign-in.
 */
public final class FakeOidcProvider implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final String issuer;
    private final RSAKey key;
    private final AtomicReference<String> claimedIssuer = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger discoveryReads = new AtomicInteger();
    private final AtomicReference<User> nextUser =
            new AtomicReference<>(User.of("alice", "alice@example.com", true));
    private final AtomicReference<String> refusal = new AtomicReference<>();
    private final Map<String, String> clients = new ConcurrentHashMap<>();
    private final Map<String, Grant> codes = new ConcurrentHashMap<>();
    private final Map<String, User> tokens = new ConcurrentHashMap<>();
    private final List<Map<String, String>> authorizeRequests = new CopyOnWriteArrayList<>();
    private volatile Duration tokenDelay = Duration.ZERO;

    private FakeOidcProvider(HttpServer server, RSAKey key) {
        this.server = server;
        this.key = key;
        this.issuer = "http://localhost:" + server.getAddress().getPort();
    }

    /**
     * @return a provider, started
     */
    public static FakeOidcProvider start() {
        try {
            HttpServer server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            FakeOidcProvider fake =
                    new FakeOidcProvider(server, new RSAKeyGenerator(2048).keyID("k1").generate());
            server.createContext("/.well-known/openid-configuration", fake::discovery);
            server.createContext("/authorize", fake::authorize);
            server.createContext("/token", fake::token);
            server.createContext("/jwks", fake::jwks);
            server.createContext("/userinfo", fake::userInfo);
            server.start();
            return fake;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return the issuer
     */
    public String issuer() {
        return issuer;
    }

    /**
     * Registers a client.
     *
     * @param clientId the client id
     * @param secret its secret
     */
    public void client(String clientId, String secret) {
        clients.put(clientId, secret);
    }

    /**
     * Who signs in at the next authorize request.
     *
     * @param user the user
     */
    public void nextUser(User user) {
        nextUser.set(user);
    }

    /**
     * Makes the token endpoint wait before it answers (a hung provider).
     *
     * @param delay the wait; zero for none
     */
    public void delayToken(Duration delay) {
        this.tokenDelay = delay;
    }

    /**
     * Makes the next authorize requests answer with an OAuth2 error.
     *
     * @param error the error code (such as {@code access_denied}), or null to sign in again
     */
    public void refuse(String error) {
        refusal.set(error);
    }

    /**
     * Makes the document name another issuer.
     *
     * @param value the issuer it names, or null for its own
     */
    public void claimIssuer(String value) {
        claimedIssuer.set(value);
    }

    /**
     * Makes the document answer with this status.
     *
     * @param value the HTTP status
     */
    public void answer(int value) {
        status.set(value);
    }

    /**
     * @return how many times the document was read
     */
    public int discoveryReads() {
        return discoveryReads.get();
    }

    /**
     * @return the query parameters of every authorize request, oldest first
     */
    public List<Map<String, String>> authorizeRequests() {
        return authorizeRequests;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void discovery(HttpExchange exchange) throws IOException {
        discoveryReads.incrementAndGet();
        String named = claimedIssuer.get() == null ? issuer : claimedIssuer.get();
        String body =
                "{\"issuer\":\""
                        + named
                        + "\","
                        + "\"authorization_endpoint\":\""
                        + issuer
                        + "/authorize\","
                        + "\"token_endpoint\":\""
                        + issuer
                        + "/token\","
                        + "\"jwks_uri\":\""
                        + issuer
                        + "/jwks\","
                        + "\"userinfo_endpoint\":\""
                        + issuer
                        + "/userinfo\","
                        + "\"response_types_supported\":[\"code\"],"
                        + "\"subject_types_supported\":[\"public\"],"
                        + "\"id_token_signing_alg_values_supported\":[\"RS256\"]}";
        send(exchange, status.get(), "application/json", body);
    }

    private void authorize(HttpExchange exchange) throws IOException {
        Map<String, String> q = form(exchange.getRequestURI().getRawQuery());
        authorizeRequests.add(q);
        String redirect = q.get("redirect_uri");

        if (!"code".equals(q.get("response_type"))
                || !clients.containsKey(q.get("client_id"))
                || redirect == null) {
            send(exchange, 400, "text/plain", "bad authorize request: " + q);
            return;
        }

        String state = q.get("state");
        String error = refusal.get();
        String location;

        if (error != null) {
            location = redirect + "?error=" + enc(error) + "&state=" + enc(state);
        } else {
            String code = UUID.randomUUID().toString();
            codes.put(
                    code,
                    new Grant(
                            q.get("client_id"),
                            redirect,
                            q.get("nonce"),
                            q.get("code_challenge"),
                            q.get("code_challenge_method"),
                            nextUser.get()));
            location = redirect + "?code=" + enc(code) + "&state=" + enc(state);
        }

        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    private void token(HttpExchange exchange) throws IOException {
        Duration delay = tokenDelay;

        if (!delay.isZero()) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        Map<String, String> f =
                form(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String[] basic = basic(exchange.getRequestHeaders().getFirst("Authorization"));
        Grant grant = codes.remove(f.getOrDefault("code", ""));

        if (basic == null || !basic[1].equals(clients.get(basic[0]))) {
            send(exchange, 401, "application/json", "{\"error\":\"invalid_client\"}");
            return;
        }

        if (grant == null
                || !grant.clientId.equals(basic[0])
                || !grant.redirectUri.equals(f.get("redirect_uri"))
                || !"authorization_code".equals(f.get("grant_type"))) {
            send(exchange, 400, "application/json", "{\"error\":\"invalid_grant\"}");
            return;
        }

        if (grant.challenge == null
                || !"S256".equals(grant.challengeMethod)
                || !grant.challenge.equals(s256(f.getOrDefault("code_verifier", "")))) {
            send(
                    exchange,
                    400,
                    "application/json",
                    "{\"error\":\"invalid_grant\",\"error_description\":\"PKCE\"}");
            return;
        }

        String access = UUID.randomUUID().toString();
        tokens.put(access, grant.user);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access_token", access);
        body.put("token_type", "Bearer");
        body.put("expires_in", 300);
        body.put("scope", "openid email profile");
        body.put("id_token", idToken(grant));
        send(exchange, 200, "application/json", JSON.writeValueAsString(body));
    }

    private void jwks(HttpExchange exchange) throws IOException {
        send(exchange, 200, "application/json", new JWKSet(key.toPublicJWK()).toString());
    }

    private void userInfo(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        User user =
                auth != null && auth.startsWith("Bearer ") ? tokens.get(auth.substring(7)) : null;

        if (user == null) {
            send(exchange, 401, "application/json", "{\"error\":\"invalid_token\"}");
            return;
        }

        send(exchange, 200, "application/json", JSON.writeValueAsString(user.claims()));
    }

    private String idToken(Grant grant) {
        long now = System.currentTimeMillis();
        JWTClaimsSet.Builder claims =
                new JWTClaimsSet.Builder()
                        .issuer(issuer)
                        .audience(grant.clientId)
                        .issueTime(new Date(now))
                        .expirationTime(new Date(now + 300_000));

        if (grant.nonce != null) {
            claims.claim("nonce", grant.nonce);
        }

        for (Map.Entry<String, Object> c : grant.user.claims().entrySet()) {
            claims.claim(c.getKey(), c.getValue());
        }

        try {
            SignedJWT jwt =
                    new SignedJWT(
                            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                            claims.build());
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    static Map<String, String> form(String raw) {
        Map<String, String> out = new LinkedHashMap<>();

        if (raw == null || raw.isEmpty()) {
            return out;
        }

        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            out.put(
                    URLDecoder.decode(k, StandardCharsets.UTF_8),
                    URLDecoder.decode(v, StandardCharsets.UTF_8));
        }

        return out;
    }

    static String[] basic(String header) {
        if (header == null || !header.startsWith("Basic ")) {
            return null;
        }

        String decoded =
                new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8);
        int colon = decoded.indexOf(':');

        if (colon < 0) {
            return null;
        }

        return new String[] {
            URLDecoder.decode(decoded.substring(0, colon), StandardCharsets.UTF_8),
            URLDecoder.decode(decoded.substring(colon + 1), StandardCharsets.UTF_8)
        };
    }

    static String s256(String verifier) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    static void send(HttpExchange exchange, int status, String type, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** A user at the provider: {@code sub}, and the claims it gives. */
    public static final class User {

        private final Map<String, Object> claims;

        private User(Map<String, Object> claims) {
            this.claims = claims;
        }

        /**
         * @param sub the subject
         * @param email the e-mail, or null
         * @param emailVerified the {@code email_verified} claim, or null to leave it out
         * @return the user, named after its subject
         */
        public static User of(String sub, String email, Boolean emailVerified) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("sub", sub);
            c.put("name", "User " + sub);

            if (email != null) {
                c.put("email", email);
            }

            if (emailVerified != null) {
                c.put("email_verified", emailVerified);
            }

            return new User(c);
        }

        /**
         * @return the claims, {@code sub} first
         */
        public Map<String, Object> claims() {
            return claims;
        }
    }

    private record Grant(
            String clientId,
            String redirectUri,
            String nonce,
            String challenge,
            String challengeMethod,
            User user) {}
}
