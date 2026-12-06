package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.issuer.CheckedIssuerChain;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.IssuerRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The {@link IssuerRepository} over {@link Database#jdbc()}. */
public final class IssuerRepositoryImpl implements IssuerRepository {

    private static final String COLUMNS =
            "id, cluster_id, state, key_store, key_ref, public_key_hash, csr, certificate, chain, "
                    + "fingerprint, not_before, not_after, name_constraint, created_by, created_at, "
                    + "activated_at";

    private final Database database;

    /**
     * @param database the database
     */
    public IssuerRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Issuer insert(Issuer i) {
        long id =
                database.jdbc()
                        .sql(
                                "INSERT INTO cluster_issuer (cluster_id, state, key_store, key_ref, public_key_hash, "
                                        + "csr, created_by, created_at) VALUES (:cluster, :state, :store, :ref, "
                                        + ":hash, :csr, :createdBy, :created) RETURNING id")
                        .param("cluster", i.clusterId())
                        .param("state", i.state().id())
                        .param("store", i.keyStore().id())
                        .param("ref", i.keyRef().orElse(null), Types.VARCHAR)
                        .param("hash", i.publicKeySha256())
                        .param("csr", i.csr())
                        .param("createdBy", i.createdBy().orElse(null), Types.BIGINT)
                        .param("created", i.createdAt().toEpochMilli())
                        .query(Long.class)
                        .single();
        return i.toBuilder().id(id).build();
    }

    @Override
    public void storeKey(long id, String sealedKey) {
        database.jdbc()
                .sql("UPDATE cluster_issuer SET private_key = :key WHERE id = :id")
                .param("key", sealedKey)
                .param("id", id)
                .update();
    }

    @Override
    public Optional<String> sealedKey(long id) {
        return database.jdbc()
                .sql("SELECT private_key FROM cluster_issuer WHERE id = :id")
                .param("id", id)
                .query((rs, row) -> Optional.ofNullable(rs.getString("private_key")))
                .optional()
                .flatMap(k -> k);
    }

    @Override
    public Optional<Issuer> find(long clusterId, IssuerState state) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM cluster_issuer WHERE cluster_id = :cluster AND state = :state")
                .param("cluster", clusterId)
                .param("state", state.id())
                .query((rs, row) -> read(rs))
                .optional();
    }

    @Override
    public boolean activate(long id, CheckedIssuerChain chain, Instant at) {
        return database.jdbc()
                        .sql(
                                "UPDATE cluster_issuer SET state = :active, certificate = :certificate, chain = :chain, "
                                        + "fingerprint = :fingerprint, not_before = :notBefore, not_after = :notAfter, "
                                        + "name_constraint = :constraint, activated_at = :at "
                                        + "WHERE id = :id AND state = :waiting")
                        .param("active", IssuerState.ACTIVE.id())
                        .param("certificate", chain.certificatePem())
                        .param("chain", chain.chainPem())
                        .param("fingerprint", chain.fingerprint())
                        .param("notBefore", chain.notBefore().toEpochMilli())
                        .param("notAfter", chain.notAfter().toEpochMilli())
                        .param("constraint", chain.nameConstraint().orElse(null), Types.VARCHAR)
                        .param("at", at.toEpochMilli())
                        .param("id", id)
                        .param("waiting", IssuerState.WAITING.id())
                        .update()
                > 0;
    }

    @Override
    public boolean delete(long id) {
        return database.jdbc()
                        .sql("DELETE FROM cluster_issuer WHERE id = :id")
                        .param("id", id)
                        .update()
                > 0;
    }

    @Override
    public List<Issuer> activeEndingBefore(Instant before) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM cluster_issuer WHERE state = :active AND not_after < :before "
                                + "ORDER BY not_after, id")
                .param("active", IssuerState.ACTIVE.id())
                .param("before", before.toEpochMilli())
                .query((rs, row) -> read(rs))
                .list();
    }

    private static Issuer read(ResultSet rs) throws SQLException {
        return Issuer.builder()
                .id(rs.getLong("id"))
                .clusterId(rs.getLong("cluster_id"))
                .state(IssuerState.fromId(rs.getString("state")))
                .keyStore(IssuerKeyStore.fromId(rs.getString("key_store")))
                .keyRef(rs.getString("key_ref"))
                .publicKeySha256(rs.getString("public_key_hash"))
                .csr(rs.getString("csr"))
                .certificate(rs.getString("certificate"))
                .chain(rs.getString("chain"))
                .fingerprint(rs.getString("fingerprint"))
                .notBefore(instant(rs, "not_before"))
                .notAfter(instant(rs, "not_after"))
                .nameConstraint(rs.getString("name_constraint"))
                .createdBy(longOrNull(rs, "created_by"))
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .activatedAt(instant(rs, "activated_at"))
                .build();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Long value = longOrNull(rs, column);
        return value == null ? null : Instant.ofEpochMilli(value);
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }
}
