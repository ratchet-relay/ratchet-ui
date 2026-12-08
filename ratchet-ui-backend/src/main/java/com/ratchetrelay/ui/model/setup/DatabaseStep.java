package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/** The database step: the three variables, and the database once open. Never a value. */
public final class DatabaseStep {

  private final VariableState url;
  private final VariableState username;
  private final VariableState password;
  private final DatabaseServer server;

  /**
   * @param url the URL's variable
   * @param username the user's variable
   * @param password the password's variable
   * @param server the open database, or null while closed
   */
  public DatabaseStep(
      VariableState url, VariableState username, VariableState password, DatabaseServer server) {
    this.url = url;
    this.username = username;
    this.password = password;
    this.server = server;
  }

  /**
   * @return the URL's variable
   */
  public VariableState url() {
    return url;
  }

  /**
   * @return the user's variable
   */
  public VariableState username() {
    return username;
  }

  /**
   * @return the password's variable
   */
  public VariableState password() {
    return password;
  }

  /**
   * @return the open database, empty while closed
   */
  public Optional<DatabaseServer> server() {
    return Optional.ofNullable(server);
  }

  @Override
  public String toString() {
    return "DatabaseStep{" + url + ", " + username + ", " + password + ", " + server + "}";
  }
}
