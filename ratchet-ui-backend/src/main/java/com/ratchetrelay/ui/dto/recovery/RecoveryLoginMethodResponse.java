package com.ratchetrelay.ui.dto.recovery;

import com.ratchetrelay.ui.model.auth.LoginMethod;

/**
 * A login method in the recovery summary; {@code POST /api/admin/providers/{slug}/test} tells
 * whether it works.
 *
 * @param slug the method's slug
 * @param kind {@code oidc}, {@code github}, {@code local} or {@code passkey}
 * @param name the name on the sign-in page
 * @param enabled whether it is on
 * @param preset whether a property sets it (it cannot be changed in the UI)
 */
public record RecoveryLoginMethodResponse(
    String slug, String kind, String name, boolean enabled, boolean preset) {

  /**
   * @param method the method
   * @return the response
   */
  public static RecoveryLoginMethodResponse of(LoginMethod method) {
    return new RecoveryLoginMethodResponse(
        method.slug(), method.kind().id(), method.displayName(), method.enabled(), method.preset());
  }
}
