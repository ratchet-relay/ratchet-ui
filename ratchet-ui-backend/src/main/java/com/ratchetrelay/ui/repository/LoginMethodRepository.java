package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The {@code auth_provider} table: the login methods made in the UI. Client secrets are stored
 * sealed; this repository never sees them in clear. Every call needs the database open.
 */
public interface LoginMethodRepository {

    /**
     * Every stored method, oldest first.
     *
     * @return the methods
     */
    List<LoginMethod> list();

    /**
     * @param slug the slug
     * @return the method, empty when there is none
     */
    Optional<LoginMethod> find(String slug);

    /**
     * Stores a new method.
     *
     * @param method the method (its {@code hasClientSecret} is not read)
     * @param sealedSecret the sealed client secret (base64), null for none
     * @param now when
     */
    void insert(LoginMethod method, String sealedSecret, Instant now);

    /**
     * Changes a method's name, client id, issuer, e-mail switch and enabled flag.
     *
     * @param method the method as it is to be (found by its slug)
     * @param sealedSecret the new sealed client secret (base64), null to keep the current one
     * @param now when
     */
    void update(LoginMethod method, String sealedSecret, Instant now);

    /**
     * @param slug the method to delete
     */
    void delete(String slug);

    /**
     * @param slug the slug
     * @return the sealed client secret (base64), empty when there is none
     */
    Optional<String> sealedSecret(String slug);
}
