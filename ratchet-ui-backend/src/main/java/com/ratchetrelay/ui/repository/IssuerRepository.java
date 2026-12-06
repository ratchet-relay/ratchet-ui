package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.issuer.CheckedIssuerChain;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The {@code cluster_issuer} table: at most one waiting and one active issuer per cluster. The
 * sealed private key is written and read apart from the {@link Issuer} value.
 */
public interface IssuerRepository {

    /**
     * Stores a new waiting issuer, with no key yet (the key's seal needs the row's id).
     *
     * @param issuer the issuer (its id is ignored), waiting
     * @return the issuer with its id
     */
    Issuer insert(Issuer issuer);

    /**
     * Stores a key kept in the database.
     *
     * @param id the issuer
     * @param sealedKey the sealed private key, base64
     */
    void storeKey(long id, String sealedKey);

    /**
     * @param id the issuer
     * @return its sealed private key, if it has one in the database
     */
    Optional<String> sealedKey(long id);

    /**
     * @param clusterId the cluster
     * @param state the state
     * @return the cluster's issuer in that state, if any
     */
    Optional<Issuer> find(long clusterId, IssuerState state);

    /**
     * Makes a waiting issuer active with its checked chain.
     *
     * @param id the issuer, waiting
     * @param chain the checked chain
     * @param at now
     * @return false when it is gone or no longer waiting
     */
    boolean activate(long id, CheckedIssuerChain chain, Instant at);

    /**
     * Deletes an issuer and its sealed key.
     *
     * @param id the issuer
     * @return false when it was not there
     */
    boolean delete(long id);

    /**
     * @param before a time
     * @return every active issuer whose intermediate ends before it, soonest first
     */
    List<Issuer> activeEndingBefore(Instant before);
}
