package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.support.Pem;
import java.security.cert.X509Certificate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The {@link UserCertRepository} over {@link Database#jdbc()}. */
public final class UserCertRepositoryImpl implements UserCertRepository {

    private static final String COLUMNS =
            "user_id, cluster_id, spiffe_id, certificate, fingerprint, key_algorithm, "
                    + "not_before, not_after, private_key, admin_all, rights_checked_at, created_at, updated_at";

    private final Database database;

    /**
     * @param database the database
     */
    public UserCertRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Optional<UserCertificate> find(long userId, long clusterId) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM user_cert WHERE user_id = :user AND cluster_id = :cluster")
                .param("user", userId)
                .param("cluster", clusterId)
                .query((rs, row) -> read(rs))
                .optional();
    }

    @Override
    public List<UserCertificate> forUser(long userId) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM user_cert WHERE user_id = :user ORDER BY cluster_id")
                .param("user", userId)
                .query((rs, row) -> read(rs))
                .list();
    }

    @Override
    public boolean save(UserCertificate c) {
        return database.inTransaction(() -> {
            boolean replaced = delete(c.userId(), c.clusterId());
            database.jdbc()
                    .sql(
                            "INSERT INTO user_cert ("
                                    + COLUMNS
                                    + ") VALUES (:user, :cluster, :spiffe, :certificate, "
                                    + ":fingerprint, :algorithm, :notBefore, :notAfter, :key, :adminAll, :checked, :created, :updated)")
                    .param("user", c.userId())
                    .param("cluster", c.clusterId())
                    .param("spiffe", c.info().spiffeId())
                    .param("certificate", c.certificate())
                    .param("fingerprint", c.info().fingerprintSha256())
                    .param("algorithm", c.info().keyAlgorithm())
                    .param("notBefore", c.info().notBefore().toEpochMilli())
                    .param("notAfter", c.info().notAfter().toEpochMilli())
                    .param("key", c.privateKey().orElse(null), Types.VARCHAR)
                    .param("adminAll", c.adminAll())
                    .param(
                            "checked",
                            c.rightsCheckedAt().map(Instant::toEpochMilli).orElse(null),
                            Types.BIGINT)
                    .param("created", c.createdAt().toEpochMilli())
                    .param("updated", c.updatedAt().toEpochMilli())
                    .update();
            return replaced;
        });
    }

    @Override
    public boolean delete(long userId, long clusterId) {
        return database.jdbc()
                        .sql(
                                "DELETE FROM user_cert WHERE user_id = :user AND cluster_id = :cluster")
                        .param("user", userId)
                        .param("cluster", clusterId)
                        .update()
                > 0;
    }

    @Override
    public int countForCluster(long clusterId) {
        return database.jdbc()
                .sql("SELECT COUNT(*) FROM user_cert WHERE cluster_id = :cluster")
                .param("cluster", clusterId)
                .query(Long.class)
                .single()
                .intValue();
    }

    @Override
    public Optional<Long> holder(long clusterId, String spiffeId) {
        database.jdbc()
                .sql(
                        "SELECT pg_advisory_xact_lock(hashtextextended("
                                + "'user_cert:' || :cluster || ':' || :spiffe, 0))")
                .param("cluster", clusterId)
                .param("spiffe", spiffeId)
                .query((rs, row) -> Boolean.TRUE)
                .list();
        return database.jdbc()
                .sql(
                        "SELECT MIN(user_id) FROM user_cert "
                                + "WHERE cluster_id = :cluster AND spiffe_id = :spiffe")
                .param("cluster", clusterId)
                .param("spiffe", spiffeId)
                .query((rs, row) -> {
                    long id = rs.getLong(1);
                    return rs.wasNull() ? Optional.<Long>empty() : Optional.of(id);
                })
                .single();
    }

    @Override
    public void recordProof(long userId, long clusterId, boolean adminAll, Instant at) {
        database.jdbc()
                .sql(
                        "UPDATE user_cert SET admin_all = :adminAll, rights_checked_at = :at "
                                + "WHERE user_id = :user AND cluster_id = :cluster")
                .param("adminAll", adminAll)
                .param("at", at.toEpochMilli())
                .param("user", userId)
                .param("cluster", clusterId)
                .update();
    }

    @Override
    public boolean hasAdminProof(long userId, Instant since, Instant now) {
        return database.jdbc()
                        .sql(
                                "SELECT COUNT(*) FROM user_cert WHERE user_id = :user AND admin_all = :yes "
                                        + "AND rights_checked_at >= :since AND not_after > :now")
                        .param("user", userId)
                        .param("yes", true)
                        .param("since", since.toEpochMilli())
                        .param("now", now.toEpochMilli())
                        .query(Long.class)
                        .single()
                > 0;
    }

    @Override
    public Set<Long> adminProofClusters(long userId, Instant since, Instant now) {
        return new HashSet<>(
                database.jdbc()
                        .sql(
                                "SELECT cluster_id FROM user_cert WHERE user_id = :user AND admin_all = :yes "
                                        + "AND rights_checked_at >= :since AND not_after > :now")
                        .param("user", userId)
                        .param("yes", true)
                        .param("since", since.toEpochMilli())
                        .param("now", now.toEpochMilli())
                        .query(Long.class)
                        .list());
    }

    @Override
    public boolean hasPrivateKey(long userId) {
        return database.jdbc()
                        .sql(
                                "SELECT COUNT(*) FROM user_cert WHERE user_id = :user AND private_key IS NOT NULL")
                        .param("user", userId)
                        .query(Long.class)
                        .single()
                > 0;
    }

    private static UserCertificate read(ResultSet rs) throws SQLException {
        String pem = rs.getString("certificate");
        List<X509Certificate> chain = Pem.certificates(pem, "stored certificate");
        X509Certificate leaf = chain.get(0);
        CertificateInfo info =
                CertificateInfo.builder()
                        .spiffeId(rs.getString("spiffe_id"))
                        .subject(leaf.getSubjectX500Principal().getName())
                        .issuer(leaf.getIssuerX500Principal().getName())
                        .serialNumber(leaf.getSerialNumber().toString(16))
                        .notBefore(Instant.ofEpochMilli(rs.getLong("not_before")))
                        .notAfter(Instant.ofEpochMilli(rs.getLong("not_after")))
                        .fingerprintSha256(rs.getString("fingerprint"))
                        .chainLength(chain.size())
                        .keyAlgorithm(rs.getString("key_algorithm"))
                        .build();
        long checked = rs.getLong("rights_checked_at");
        boolean neverChecked = rs.wasNull();
        return UserCertificate.builder(rs.getLong("user_id"), rs.getLong("cluster_id"))
                .info(info)
                .certificate(pem)
                .privateKey(rs.getString("private_key"))
                .adminAll(rs.getBoolean("admin_all"))
                .rightsCheckedAt(neverChecked ? null : Instant.ofEpochMilli(checked))
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .updatedAt(Instant.ofEpochMilli(rs.getLong("updated_at")))
                .build();
    }
}
