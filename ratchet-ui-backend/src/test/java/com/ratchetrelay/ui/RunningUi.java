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
 * The whole application, started in this JVM on free ports over a data directory, with an HTTP client
 * that keeps cookies and sends the CSRF header as the single-page app does.
 */
public final class RunningUi implements AutoCloseable {

    private static final AtomicInteger RUNS = new AtomicInteger();
    private static final Pattern TOKEN = Pattern.compile("Setup token: ([0-9A-Z-]+)");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ConfigurableApplicationContext context;
    private final Path log;
    private final int port;
    private final int managementPort;
    private final CookieManager cookies = new CookieManager();
    private final HttpClient http;

    private RunningUi(ConfigurableApplicationContext context, Path log) {
        this.context = context;
        this.log = log;
        this.port = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
        this.managementPort = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.management.port"));
        this.http = HttpClient.newBuilder().cookieHandler(cookies).build();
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

    /** Opens a setup session with this run's token. */
    public void openSetupSession() {
        Reply r = post("/api/setup/session", "{\"token\":\"" + token() + "\"}");
        if (r.status() != 204) {
            throw new IllegalStateException("setup session refused: " + r);
        }
    }

    public Reply get(String path) {
        return send(HttpRequest.newBuilder(uri(port, path)).GET(), true);
    }

    public Reply management(String path) {
        return send(HttpRequest.newBuilder(uri(managementPort, path)).GET(), false);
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
        return send(HttpRequest.newBuilder(uri(port, path)).DELETE(), true);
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

    /** Opens a setup session and does steps 2 to 4: public URL, SQLite, master key file. */
    public void setupThroughMasterKey() {
        openSetupSession();
        expect(200, put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"));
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

    /** A new client of the same server: no session, no cookies. */
    public RunningUi.Client freshClient() {
        return new Client();
    }

    @Override
    public void close() {
        context.close();
    }

    private HttpRequest.Builder withJson(String path) {
        return HttpRequest.newBuilder(uri(port, path)).header("Content-Type", "application/json");
    }

    private Reply send(HttpRequest.Builder request, boolean csrf) {
        if (csrf) {
            if (csrfCookie() == null) {
                exchange(HttpRequest.newBuilder(uri(port, "/api/setup")).GET().build());
            }
            String value = csrfCookie();
            if (value != null) {
                request.header("X-XSRF-TOKEN", value);
            }
        }
        return exchange(request.build());
    }

    private String csrfCookie() {
        for (HttpCookie c : cookies.getCookieStore().getCookies()) {
            if (c.getName().equals("XSRF-TOKEN")) {
                return c.getValue();
            }
        }
        return null;
    }

    private Reply exchange(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return new Reply(response.statusCode(), response.body(),
                response.headers().firstValue("Content-Type").orElse(""));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static URI uri(int port, String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** Another client: its own cookies. */
    public final class Client {

        private final CookieManager own = new CookieManager();
        private final HttpClient client = HttpClient.newBuilder().cookieHandler(own).build();

        public Reply put(String path, String json) {
            try {
                client.send(HttpRequest.newBuilder(uri(port, "/api/setup")).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
                HttpRequest.Builder b = HttpRequest.newBuilder(uri(port, path))
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(json));
                List<HttpCookie> list = own.getCookieStore().getCookies();
                for (HttpCookie c : list) {
                    if (c.getName().equals("XSRF-TOKEN")) {
                        b.header("X-XSRF-TOKEN", c.getValue());
                    }
                }
                HttpResponse<String> r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
                return new Reply(r.statusCode(), r.body(), r.headers().firstValue("Content-Type").orElse(""));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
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
