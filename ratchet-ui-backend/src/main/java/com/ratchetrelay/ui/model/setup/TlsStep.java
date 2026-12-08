package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/**
 * The TLS step as the wizard shows it: the choice made, the two variables, the port, whether this
 * app serves HTTPS now, where a switch stands, and the certificate (served, or to be served).
 */
public final class TlsStep {

  private final TlsChoice choice;
  private final VariableState certificate;
  private final VariableState key;
  private final int port;
  private final boolean portPreset;
  private final boolean serving;
  private final TlsSwitch switchState;
  private final TlsCertificate checked;

  private TlsStep(Builder b) {
    this.choice = b.choice;
    this.certificate = b.certificate;
    this.key = b.key;
    this.port = b.port;
    this.portPreset = b.portPreset;
    this.serving = b.serving;
    this.switchState = b.switchState;
    this.checked = b.checked;
  }

  /**
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * @return the choice, empty until made
   */
  public Optional<TlsChoice> choice() {
    return Optional.ofNullable(choice);
  }

  /**
   * @return the certificate's variable
   */
  public VariableState certificate() {
    return certificate;
  }

  /**
   * @return the key's variable
   */
  public VariableState key() {
    return key;
  }

  /**
   * @return the port served now, or the one a switch goes to
   */
  public int port() {
    return port;
  }

  /**
   * @return whether the port is set above the config file (the step cannot change it)
   */
  public boolean portPreset() {
    return portPreset;
  }

  /**
   * @return whether this app serves HTTPS now
   */
  public boolean serving() {
    return serving;
  }

  /**
   * @return where a switch stands
   */
  public TlsSwitch switchState() {
    return switchState;
  }

  /**
   * @return the certificate served, or the one a switch is to serve; empty on plain HTTP
   */
  public Optional<TlsCertificate> checked() {
    return Optional.ofNullable(checked);
  }

  @Override
  public String toString() {
    return "TlsStep{choice=" + choice + ", serving=" + serving + ", switch=" + switchState + "}";
  }

  /** Builds a {@link TlsStep}. */
  public static final class Builder {

    private TlsChoice choice;
    private VariableState certificate;
    private VariableState key;
    private int port;
    private boolean portPreset;
    private boolean serving;
    private TlsSwitch switchState = TlsSwitch.NONE;
    private TlsCertificate checked;

    private Builder() {}

    /**
     * @param value the choice, or null
     * @return this builder
     */
    public Builder choice(TlsChoice value) {
      this.choice = value;
      return this;
    }

    /**
     * @param certificateValue the certificate's variable
     * @param keyValue the key's variable
     * @return this builder
     */
    public Builder variables(VariableState certificateValue, VariableState keyValue) {
      this.certificate = certificateValue;
      this.key = keyValue;
      return this;
    }

    /**
     * @param value the port
     * @param preset whether it is set above the config file
     * @return this builder
     */
    public Builder port(int value, boolean preset) {
      this.port = value;
      this.portPreset = preset;
      return this;
    }

    /**
     * @param value whether this app serves HTTPS now
     * @return this builder
     */
    public Builder serving(boolean value) {
      this.serving = value;
      return this;
    }

    /**
     * @param value where a switch stands
     * @return this builder
     */
    public Builder switchState(TlsSwitch value) {
      this.switchState = value;
      return this;
    }

    /**
     * @param value the certificate, or null
     * @return this builder
     */
    public Builder checked(TlsCertificate value) {
      this.checked = value;
      return this;
    }

    /**
     * @return the step
     */
    public TlsStep build() {
      return new TlsStep(this);
    }
  }
}
