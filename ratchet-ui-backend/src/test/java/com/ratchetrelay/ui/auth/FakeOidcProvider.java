package com.ratchetrelay.ui.auth;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An OpenID Connect provider in the test JVM, on {@code http://localhost:<port>}. Serves its discovery
 * document; tests can make it lie about its issuer or fail. (U2b adds sign-in itself.)
 */
public final class FakeOidcProvider implements AutoCloseable {

    private final HttpServer server;
    private final String issuer;
    private final AtomicReference<String> claimedIssuer = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger discoveryReads = new AtomicInteger();

    private FakeOidcProvider(HttpServer server) {
        this.server = server;
        this.issuer = "http://localhost:" + server.getAddress().getPort();
    }

    /** @return a provider, started */
    public static FakeOidcProvider start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            FakeOidcProvider fake = new FakeOidcProvider(server);
            server.createContext("/.well-known/openid-configuration", fake::discovery);
            server.start();
            return fake;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @return the issuer */
    public String issuer() {
        return issuer;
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

    /** @return how many times the document was read */
    public int discoveryReads() {
        return discoveryReads.get();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void discovery(HttpExchange exchange) throws IOException {
        discoveryReads.incrementAndGet();
        String named = claimedIssuer.get() == null ? issuer : claimedIssuer.get();
        String body = "{\"issuer\":\"" + named + "\","
            + "\"authorization_endpoint\":\"" + issuer + "/authorize\","
            + "\"token_endpoint\":\"" + issuer + "/token\","
            + "\"jwks_uri\":\"" + issuer + "/jwks\","
            + "\"userinfo_endpoint\":\"" + issuer + "/userinfo\","
            + "\"response_types_supported\":[\"code\"],"
            + "\"subject_types_supported\":[\"public\"],"
            + "\"id_token_signing_alg_values_supported\":[\"RS256\"]}";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status.get(), bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
