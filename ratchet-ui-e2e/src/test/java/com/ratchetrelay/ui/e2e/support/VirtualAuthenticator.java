package com.ratchetrelay.ui.e2e.support;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.CDPSession;
import com.microsoft.playwright.Page;

/**
 * A virtual WebAuthn authenticator in Chromium (the DevTools {@code WebAuthn} domain) for one page:
 * a platform authenticator (internal transport, CTAP 2.1) with resident keys, user verification
 * that always succeeds, and the PRF extension, which the B unlock needs. It answers every ceremony
 * at once, without a prompt.
 */
public final class VirtualAuthenticator {

  private static final String OPTIONS =
      """
      {
        "options": {
          "protocol": "ctap2",
          "ctap2Version": "ctap2_1",
          "transport": "internal",
          "hasResidentKey": true,
          "hasUserVerification": true,
          "isUserVerified": true,
          "hasPrf": true,
          "automaticPresenceSimulation": true
        }
      }
      """;

  private final CDPSession devTools;
  private final String id;

  private VirtualAuthenticator(CDPSession devTools, String id) {
    this.devTools = devTools;
    this.id = id;
  }

  /**
   * Adds an authenticator to the page's browser tab.
   *
   * @param page the page
   * @return the authenticator
   */
  public static VirtualAuthenticator attach(Page page) {
    CDPSession devTools = page.context().newCDPSession(page);
    devTools.send("WebAuthn.enable");
    JsonObject options = JsonParser.parseString(OPTIONS).getAsJsonObject();
    JsonObject added = devTools.send("WebAuthn.addVirtualAuthenticator", options);
    return new VirtualAuthenticator(devTools, added.get("authenticatorId").getAsString());
  }

  /**
   * @return how many credentials (passkeys) the authenticator holds
   */
  public int credentialCount() {
    JsonObject which = new JsonObject();
    which.addProperty("authenticatorId", id);
    return devTools.send("WebAuthn.getCredentials", which).getAsJsonArray("credentials").size();
  }
}
