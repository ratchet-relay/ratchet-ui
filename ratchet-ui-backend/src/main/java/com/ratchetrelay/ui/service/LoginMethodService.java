package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodCheck;
import java.util.List;
import java.util.Optional;

/**
 * The login methods: those set by properties or environment variables (presets, kept in memory,
 * never changed here) and those stored by the wizard or an admin. At most one GitHub and one local
 * method. Every change is audited.
 */
public interface LoginMethodService {

  /**
   * Every method: presets first, then stored ones by creation.
   *
   * @return the methods
   */
  List<LoginMethod> list();

  /**
   * One method.
   *
   * @param slug its slug
   * @return the method
   */
  Optional<LoginMethod> find(String slug);

  /**
   * @return whether local accounts are on (the method {@code local}, preset or stored, enabled)
   */
  boolean localAccountsOn();

  /**
   * Stores a new method. OIDC: the issuer's discovery document is read first; a failure refuses it.
   *
   * @param change the method
   * @return the method stored
   * @throws com.ratchetrelay.ui.exception.RefusedException INVALID, or EXISTS (slug, or a second
   *     GitHub or local)
   */
  LoginMethod create(LoginMethodChange change);

  /**
   * Changes a stored method; the slug and the kind stay.
   *
   * @param slug its slug
   * @param change what changes
   * @return the method
   * @throws com.ratchetrelay.ui.exception.RefusedException INVALID, NOT_FOUND, or PRESET
   */
  LoginMethod update(String slug, LoginMethodChange change);

  /**
   * Deletes a stored method.
   *
   * @param slug its slug
   * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND or PRESET
   */
  void delete(String slug);

  /**
   * Tests a method now: OIDC reads the discovery document again.
   *
   * @param slug its slug
   * @return what it found
   * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND
   */
  LoginMethodCheck test(String slug);

  /**
   * A method's client secret, for the sign-in itself. Never shown, logged or audited.
   *
   * @param slug its slug
   * @return the secret, empty for local accounts or an unknown slug
   */
  Optional<String> clientSecret(String slug);
}
