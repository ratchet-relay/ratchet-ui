package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/**
 * What the operator's config file and environment give this app, as the wizard shows it after the
 * token: never a secret.
 */
public final class Environment {

  private final String configFile;
  private final PublicUrl publicUrl;
  private final int port;
  private final TlsCertificate certificate;
  private final DatabaseServer database;
  private final String masterKeyId;

  private Environment(Builder b) {
    this.configFile = b.configFile;
    this.publicUrl = b.publicUrl;
    this.port = b.port;
    this.certificate = b.certificate;
    this.database = b.database;
    this.masterKeyId = b.masterKeyId;
  }

  /**
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * @return the config file's path
   */
  public String configFile() {
    return configFile;
  }

  /**
   * @return the public URL
   */
  public PublicUrl publicUrl() {
    return publicUrl;
  }

  /**
   * @return the app's port
   */
  public int port() {
    return port;
  }

  /**
   * @return whether the port serves HTTPS
   */
  public boolean https() {
    return certificate != null;
  }

  /**
   * @return the certificate served, empty on plain HTTP
   */
  public Optional<TlsCertificate> certificate() {
    return Optional.ofNullable(certificate);
  }

  /**
   * @return the database, empty while it cannot be opened
   */
  public Optional<DatabaseServer> database() {
    return Optional.ofNullable(database);
  }

  /**
   * @return the master key's id, empty when the key given cannot be used
   */
  public Optional<String> masterKeyId() {
    return Optional.ofNullable(masterKeyId);
  }

  @Override
  public String toString() {
    return "Environment{" + configFile + ", " + publicUrl + ", port=" + port + "}";
  }

  /** Builds an {@link Environment}. */
  public static final class Builder {

    private String configFile;
    private PublicUrl publicUrl;
    private int port;
    private TlsCertificate certificate;
    private DatabaseServer database;
    private String masterKeyId;

    private Builder() {}

    /**
     * @param path the config file's path
     * @param url the public URL
     * @param value the app's port
     * @return this builder
     */
    public Builder served(String path, PublicUrl url, int value) {
      this.configFile = path;
      this.publicUrl = url;
      this.port = value;
      return this;
    }

    /**
     * @param value the certificate served, or null on plain HTTP
     * @return this builder
     */
    public Builder certificate(TlsCertificate value) {
      this.certificate = value;
      return this;
    }

    /**
     * @param value the database, or null
     * @return this builder
     */
    public Builder database(DatabaseServer value) {
      this.database = value;
      return this;
    }

    /**
     * @param value the master key's id, or null
     * @return this builder
     */
    public Builder masterKeyId(String value) {
      this.masterKeyId = value;
      return this;
    }

    /**
     * @return the environment
     */
    public Environment build() {
      return new Environment(this);
    }
  }
}
