package com.ratchetrelay.ui.model.setup;

/**
 * What the start found of the database: the server's product and version, the database and the
 * user. Shown by wizard step 3.
 */
public final class DatabaseServer {

    private final String product;
    private final String version;
    private final String database;
    private final String user;

    /**
     * @param product the product, {@code PostgreSQL}
     * @param version the server version
     * @param database the database
     * @param user the user
     */
    public DatabaseServer(String product, String version, String database, String user) {
        this.product = product;
        this.version = version;
        this.database = database;
        this.user = user;
    }

    /**
     * @return the product
     */
    public String product() {
        return product;
    }

    /**
     * @return the server version
     */
    public String version() {
        return version;
    }

    /**
     * @return the database
     */
    public String database() {
        return database;
    }

    /**
     * @return the user
     */
    public String user() {
        return user;
    }

    @Override
    public String toString() {
        return product + " " + version + ", database " + database + ", user " + user;
    }
}
