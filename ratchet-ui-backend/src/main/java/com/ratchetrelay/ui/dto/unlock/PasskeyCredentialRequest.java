package com.ratchetrelay.ui.dto.unlock;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A WebAuthn answer, with the PRF output (base64url of {@code results.first}) in its own field.
 *
 * @param credential the credential as JSON ({@code PublicKeyCredential.toJSON()})
 * @param prf the PRF output, or null
 */
public record PasskeyCredentialRequest(JsonNode credential, @Nullable String prf) {

  @Override
  public String toString() {
    return "CredentialRequest{prf=" + (prf == null ? "none" : "(hidden)") + "}";
  }
}
