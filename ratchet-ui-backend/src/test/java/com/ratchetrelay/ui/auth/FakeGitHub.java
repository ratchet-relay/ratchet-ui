package com.ratchetrelay.ui.auth;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * GitHub's OAuth2 and REST endpoints as the UI uses them, in the test JVM: authorize (signs in
 * {@link #nextUser} at once), access token (client secret, PKCE), {@code GET /user}, {@code GET
 * /user/emails}. Point {@code ratchet.ui.github.*} at {@link #properties()}.
 */
public final class FakeGitHub implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final String base;
    private final AtomicReference<User> nextUser = new AtomicReference<>();
    private final Map<String, String> clients = new ConcurrentHashMap<>();
    private final Map<String, Object[]> codes = new ConcurrentHashMap<>();
    private final Map<String, User> tokens = new ConcurrentHashMap<>();

    private FakeGitHub(HttpServer server) {
        this.server = server;
        this.base = "http://localhost:" + server.getAddress().getPort();
    }

    /**
     * @return a fake, started
     */
    public static FakeGitHub start() {
        try {
            HttpServer server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            FakeGitHub fake = new FakeGitHub(server);
            server.createContext("/login/oauth/authorize", fake::authorize);
            server.createContext("/login/oauth/access_token", fake::token);
            server.createContext("/api/user/emails", fake::emails);
            server.createContext("/api/user", fake::user);
            server.start();
            return fake;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @return the {@code ratchet.ui.github.*} properties that point the UI here
     */
    public Map<String, String> properties() {
        return Map.of(
                "ratchet.ui.github.authorization-uri",
                base + "/login/oauth/authorize",
                "ratchet.ui.github.token-uri",
                base + "/login/oauth/access_token",
                "ratchet.ui.github.api-uri",
                base + "/api");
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

    @Override
    public void close() {
        server.stop(0);
    }

    private void authorize(HttpExchange exchange) throws IOException {
        Map<String, String> q = FakeOidcProvider.form(exchange.getRequestURI().getRawQuery());

        if (!clients.containsKey(q.get("client_id")) || q.get("redirect_uri") == null) {
            FakeOidcProvider.send(exchange, 400, "text/plain", "bad authorize request");
            return;
        }

        String code = UUID.randomUUID().toString();
        codes.put(code, new Object[] {q.get("client_id"), q.get("code_challenge"), nextUser.get()});
        exchange.getResponseHeaders()
                .add(
                        "Location",
                        q.get("redirect_uri")
                                + "?code="
                                + FakeOidcProvider.enc(code)
                                + "&state="
                                + FakeOidcProvider.enc(q.get("state")));
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    private void token(HttpExchange exchange) throws IOException {
        Map<String, String> f =
                FakeOidcProvider.form(
                        new String(
                                exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String[] basic =
                FakeOidcProvider.basic(exchange.getRequestHeaders().getFirst("Authorization"));
        Object[] grant = codes.remove(f.getOrDefault("code", ""));

        if (basic == null
                || !basic[1].equals(clients.get(basic[0]))
                || grant == null
                || !grant[0].equals(basic[0])
                || grant[1] == null
                || !grant[1].equals(FakeOidcProvider.s256(f.getOrDefault("code_verifier", "")))) {
            FakeOidcProvider.send(
                    exchange, 400, "application/json", "{\"error\":\"bad_verification_code\"}");
            return;
        }

        String access = "gho_" + UUID.randomUUID().toString().replace("-", "");
        tokens.put(access, (User) grant[2]);
        FakeOidcProvider.send(
                exchange,
                200,
                "application/json",
                "{\"access_token\":\""
                        + access
                        + "\",\"token_type\":\"bearer\",\"scope\":\"read:user,user:email\"}");
    }

    private void user(HttpExchange exchange) throws IOException {
        User u = signedIn(exchange);

        if (u == null) {
            return;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", u.id);
        body.put("login", u.login);
        body.put("name", u.name);
        FakeOidcProvider.send(exchange, 200, "application/json", JSON.writeValueAsString(body));
    }

    private void emails(HttpExchange exchange) throws IOException {
        User u = signedIn(exchange);

        if (u == null) {
            return;
        }

        FakeOidcProvider.send(exchange, 200, "application/json", JSON.writeValueAsString(u.emails));
    }

    private User signedIn(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        User u = auth != null && auth.startsWith("Bearer ") ? tokens.get(auth.substring(7)) : null;

        if (u == null || exchange.getRequestHeaders().getFirst("User-Agent") == null) {
            FakeOidcProvider.send(
                    exchange, 401, "application/json", "{\"message\":\"Requires authentication\"}");
            return null;
        }

        return u;
    }

    /** A GitHub user: numeric id, login, name, e-mail addresses. */
    public static final class User {

        private final long id;
        private final String login;
        private final String name;
        private final List<Map<String, Object>> emails = new ArrayList<>();

        /**
         * @param id the numeric id
         * @param login the login
         * @param name the name, or null
         */
        public User(long id, String login, String name) {
            this.id = id;
            this.login = login;
            this.name = name;
        }

        /**
         * Adds an address.
         *
         * @param address the address
         * @param primary whether it is the primary one
         * @param verified whether GitHub verified it
         * @return this user
         */
        public User email(String address, boolean primary, boolean verified) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("email", address);
            e.put("primary", primary);
            e.put("verified", verified);
            e.put("visibility", primary ? "public" : null);
            emails.add(e);
            return this;
        }
    }
}
