package com.ratchetrelay.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole application, started in this JVM on free ports over a data directory, with a browser-like
 * HTTP client that keeps cookies and sends the CSRF header as the single-page app does. More browsers
 * (each with its own cookies) come from {@link #freshClient()}.
 */
public final class RunningUi implements AutoCloseable {

    private static final AtomicInteger RUNS = new AtomicInteger();
    private static final Pattern TOKEN = Pattern.compile("Setup token: ([0-9A-Z-]+)");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ConfigurableApplicationContext context;
    private final Path log;
    private final int port;
    private final int managementPort;
    private final Browser main;

    private RunningUi(ConfigurableApplicationContext context, Path log) {
        this.context = context;
        this.log = log;
        this.port = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
        this.managementPort = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.management.port"));
        this.main = new Browser("localhost");
    }

    /**
     * Starts the application.
     *
     * @param dataDirectory the data directory
     * @param properties    more properties (presets)
     * @return the running application
     */
    public static RunningUi start(Path dataDirectory, Map<String, String> properties) {
        Path log = dataDirectory.toAbsolutePath().getParent().resolve("ui-" + RUNS.incrementAndGet() + ".log");
        Map<String, Object> all = new HashMap<>();
        all.put("ratchet.ui.data-dir", dataDirectory.toString());
        all.put("server.port", "0");
        all.put("management.server.port", "0");
        all.put("logging.file.name", log.toString());
        all.putAll(properties);
        // As command line arguments: they win over application.properties, as an operator's flags do.
        List<String> args = new ArrayList<>();
        for (Map.Entry<String, Object> e : all.entrySet()) {
            args.add("--" + e.getKey() + "=" + e.getValue());
        }
        ConfigurableApplicationContext context = new SpringApplicationBuilder(RatchetUiApplication.class)
            .run(args.toArray(new String[0]));
        return new RunningUi(context, log);
    }

    public static RunningUi start(Path dataDirectory) {
        return start(dataDirectory, Map.of());
    }

    /** The setup token printed by this run. */
    public String token() {
        try {
            Matcher m = TOKEN.matcher(Files.readString(log, StandardCharsets.UTF_8));
            String found = null;
            while (m.find()) {
                found = m.group(1);
            }
            if (found == null) {
                throw new IllegalStateException("no setup token in " + log);
            }
            return found;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @return {@code http://localhost:<port>}: a public URL the redirects of a sign-in come back to */
    public String baseUrl() {
        return "http://localhost:" + port;
    }

    /** @return the default browser */
    public Browser browser() {
        return main;
    }

    /** Opens a setup session with this run's token. */
    public void openSetupSession() {
        main.openSetupSession();
    }

    public Reply get(String path) {
        return main.get(path);
    }

    public Reply management(String path) {
        return main.send(HttpRequest.newBuilder(uri(managementPort, path)).GET(), false);
    }

    public Reply post(String path, String json) {
        return main.post(path, json);
    }

    public Reply postWithoutCsrf(String path, String json) {
        return main.postWithoutCsrf(path, json);
    }

    public Reply put(String path, String json) {
        return main.put(path, json);
    }

    public Reply delete(String path) {
        return main.delete(path);
    }

    /**
     * A bean of the running application.
     *
     * @param type its type
     * @param <T>  its type
     * @return the bean
     */
    public <T> T bean(Class<T> type) {
        return context.getBean(type);
    }

    /** Opens a setup session and does steps 2 to 4: public URL https://ui.example.com, SQLite, master key file. */
    public void setupThroughMasterKey() {
        setupThroughMasterKey("https://ui.example.com");
    }

    /**
     * Opens a setup session and does steps 2 to 4: the public URL, SQLite, master key file.
     *
     * @param publicUrl the public URL ({@link #baseUrl()} for sign-ins that come back here)
     */
    public void setupThroughMasterKey(String publicUrl) {
        openSetupSession();
        expect(200, put("/api/setup/public-url", "{\"url\":\"" + publicUrl + "\"}"));
        expect(200, put("/api/setup/database", "{\"kind\":\"sqlite\"}"));
        expect(200, put("/api/setup/master-key", "{\"source\":\"file\"}"));
    }

    /**
     * Checks a status.
     *
     * @param status the status expected
     * @param reply  the answer
     * @return the answer
     */
    public static Reply expect(int status, Reply reply) {
        if (reply.status() != status) {
            throw new AssertionError("expected HTTP " + status + ", got " + reply);
        }
        return reply;
    }

    /** A new browser on the same server: no session, no cookies. */
    public Browser freshClient() {
        return new Browser("localhost");
    }

    /**
     * A new browser that reaches the server by another address, so the server sees another client
     * address: {@code [::1]} (IPv6 loopback) instead of 127.0.0.1.
     *
     * @param host the host, such as {@code [::1]}
     * @return the browser
     */
    public Browser freshClient(String host) {
        return new Browser(host);
    }

    @Override
    public void close() {
        context.close();
    }

    private static URI uri(int port, String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** A browser: its own cookies; follows redirects by hand, across hosts (the UI and a fake provider). */
    public final class Browser {

        private final String host;
        private final CookieManager cookies = new CookieManager();
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

        private Browser(String host) {
            this.host = host;
        }

        private URI here(String path) {
            return URI.create("http://" + host + ":" + port + path);
        }

        /** Opens a setup session with this run's token. */
        public void openSetupSession() {
            Reply r = post("/api/setup/session", "{\"token\":\"" + token() + "\"}");
            if (r.status() != 204) {
                throw new IllegalStateException("setup session refused: " + r);
            }
        }

        public Reply get(String path) {
            return send(HttpRequest.newBuilder(here(path)).GET(), true);
        }

        public Reply post(String path, String json) {
            return send(withJson(path).POST(HttpRequest.BodyPublishers.ofString(json)), true);
        }

        public Reply postWithoutCsrf(String path, String json) {
            return send(withJson(path).POST(HttpRequest.BodyPublishers.ofString(json)), false);
        }

        public Reply put(String path, String json) {
            return send(withJson(path).PUT(HttpRequest.BodyPublishers.ofString(json)), true);
        }

        public Reply delete(String path) {
            return send(HttpRequest.newBuilder(here(path)).DELETE(), true);
        }

        /**
         * Goes to a page and follows the redirects (at most 10), as a browser does.
         *
         * @param pathOrUrl a path on the UI, or an absolute URL
         * @return the last address and its answer
         */
        public Visit browse(String pathOrUrl) {
            URI at = pathOrUrl.startsWith("http") ? URI.create(pathOrUrl) : here(pathOrUrl);
            List<URI> path = new ArrayList<>();
            for (int hop = 0; hop < 10; hop++) {
                path.add(at);
                HttpResponse<String> r = raw(HttpRequest.newBuilder(at).GET().build());
                String location = r.headers().firstValue("Location").orElse(null);
                if (r.statusCode() / 100 != 3 || location == null) {
                    return new Visit(at, path, new Reply(r.statusCode(), r.body(),
                        r.headers().firstValue("Content-Type").orElse("")));
                }
                at = at.resolve(location);
            }
            throw new IllegalStateException("more than 10 redirects: " + path);
        }

        /**
         * Signs in through a login method: from {@code /oauth2/authorization/<slug>} through the provider
         * and back.
         *
         * @param slug the method
         * @return where the browser ended: {@code /}, or {@code /?signin=...}
         */
        public String signIn(String slug) {
            Visit v = browse("/oauth2/authorization/" + slug);
            URI at = v.at();
            return at.getRawPath() + (at.getRawQuery() == null ? "" : "?" + at.getRawQuery());
        }

        /**
         * A cookie's value.
         *
         * @param name its name
         * @return the value, or null
         */
        public String cookie(String name) {
            for (HttpCookie c : cookies.getCookieStore().getCookies()) {
                if (c.getName().equals(name)) {
                    return c.getValue();
                }
            }
            return null;
        }

        private HttpRequest.Builder withJson(String path) {
            return HttpRequest.newBuilder(here(path)).header("Content-Type", "application/json");
        }

        private Reply send(HttpRequest.Builder request, boolean csrf) {
            if (csrf) {
                if (cookie("XSRF-TOKEN") == null) {
                    raw(HttpRequest.newBuilder(here("/api/setup")).GET().build());
                }
                String value = cookie("XSRF-TOKEN");
                if (value != null) {
                    request.header("X-XSRF-TOKEN", value);
                }
            }
            HttpResponse<String> response = raw(request.build());
            return new Reply(response.statusCode(), response.body(),
                response.headers().firstValue("Content-Type").orElse(""));
        }

        private HttpResponse<String> raw(HttpRequest request) {
            try {
                return http.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    /** Where a browse ended: the last address, every address on the way, and the last answer. */
    public record Visit(URI at, List<URI> path, Reply reply) {
    }

    /** An HTTP answer. */
    public record Reply(int status, String body, String contentType) {

        public JsonNode json() {
            return JSON.readTree(body);
        }

        /** The state of a wizard step in a {@code GET /api/setup} body. */
        public String step(String name) {
            for (JsonNode s : json().get("steps")) {
                if (s.get("step").asString().equals(name)) {
                    return s.get("state").asString();
                }
            }
            throw new IllegalArgumentException("no step " + name + " in " + body);
        }
    }
}
