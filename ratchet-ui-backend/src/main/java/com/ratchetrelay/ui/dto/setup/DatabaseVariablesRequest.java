package com.ratchetrelay.ui.dto.setup;

/**
 * The database step: the names of the variables holding the JDBC URL, the user and the password.
 */
public record DatabaseVariablesRequest(String url, String username, String password) {}
