package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/** What a connection test found: the server and version, or why it failed. */
public final class DatabaseProbe {

    private final boolean ok;
    private final String product;
    private final String version;
    private final String problem;

    private DatabaseProbe(boolean ok, String product, String version, String problem) {
        this.ok = ok;
        this.product = product;
        this.version = version;
        this.problem = problem;
    }

    public static DatabaseProbe ok(String product, String version) {
        return new DatabaseProbe(true, product, version, null);
    }

    public static DatabaseProbe failed(String problem) {
        return new DatabaseProbe(false, null, null, problem);
    }

    /**
     * @return true when the database can be used
     */
    public boolean isOk() {
        return ok;
    }

    /**
     * @return the database product, empty when the test failed
     */
    public Optional<String> product() {
        return Optional.ofNullable(product);
    }

    /**
     * @return the server version, empty when the test failed
     */
    public Optional<String> version() {
        return Optional.ofNullable(version);
    }

    /**
     * @return why the test failed, empty when it passed
     */
    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    @Override
    public String toString() {
        return ok
                ? "DatabaseProbe{ok, " + product + " " + version + "}"
                : "DatabaseProbe{failed: " + problem + "}";
    }
}
