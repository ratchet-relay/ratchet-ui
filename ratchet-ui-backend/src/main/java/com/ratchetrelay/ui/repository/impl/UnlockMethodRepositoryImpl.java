package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.crypto.KdfParameters;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.PasskeyState;
import com.ratchetrelay.ui.model.unlock.UnlockPassphrase;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** The {@link UnlockMethodRepository} over {@link Database#jdbc()}. */
public final class UnlockMethodRepositoryImpl implements UnlockMethodRepository {

    private static final String PASSKEY_COLUMNS =
            "id, user_id, credential_id, public_key, sign_count, uv_initialized, "
                    + "backup_eligible, backup_state, transports, attestation_object, client_data, label, state, wrapped_key, "
                    + "created_at, last_used_at";
    private static final String PASSPHRASE_COLUMNS =
            "user_id, kdf, kdf_params, salt, wrapped_key, created_at, updated_at";

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public UnlockMethodRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Optional<String> passkeyHandle(long userId) {
        return database.jdbc()
                .sql(
                        "SELECT passkey_handle FROM app_user WHERE id = :id AND passkey_handle IS NOT NULL")
                .param("id", userId)
                .query(String.class)
                .optional();
    }

    @Override
    public void setPasskeyHandle(long userId, String handle) {
        database.jdbc()
                .sql(
                        "UPDATE app_user SET passkey_handle = :handle WHERE id = :id AND passkey_handle IS NULL")
                .param("handle", handle)
                .param("id", userId)
                .update();
    }

    @Override
    public Optional<Long> userByPasskeyHandle(String handle) {
        return database.jdbc()
                .sql("SELECT id FROM app_user WHERE passkey_handle = :handle")
                .param("handle", handle)
                .query(Long.class)
                .optional();
    }

    @Override
    public Passkey addPasskey(Passkey p) {
        // RETURNING runs on SQLite (3.35+) and PostgreSQL alike.
        long id =
                database.jdbc()
                        .sql(
                                "INSERT INTO passkey (user_id, credential_id, public_key, sign_count, uv_initialized, backup_eligible, "
                                        + "backup_state, transports, attestation_object, client_data, label, state, wrapped_key, created_at, "
                                        + "last_used_at) VALUES (:user, :credential, :publicKey, :signCount, :uv, :be, :bs, :transports, "
                                        + ":attestation, :clientData, :label, :state, :wrapped, :created, :lastUsed) RETURNING id")
                        .param("user", p.userId())
                        .param("credential", p.credentialId())
                        .param("publicKey", p.publicKey())
                        .param("signCount", p.signCount())
                        .param("uv", p.uvInitialized())
                        .param("be", p.backupEligible())
                        .param("bs", p.backupState())
                        .param(
                                "transports",
                                p.transports().isEmpty() ? null : String.join(",", p.transports()),
                                Types.VARCHAR)
                        .param("attestation", p.attestationObject().orElse(null), Types.VARCHAR)
                        .param("clientData", p.clientData().orElse(null), Types.VARCHAR)
                        .param("label", p.label())
                        .param("state", p.state().id())
                        .param("wrapped", p.wrappedKey().orElse(null), Types.VARCHAR)
                        .param("created", p.createdAt().toEpochMilli())
                        .param(
                                "lastUsed",
                                p.lastUsedAt().map(Instant::toEpochMilli).orElse(null),
                                Types.BIGINT)
                        .query(Long.class)
                        .single();
        return passkey(id).orElseThrow();
    }

    @Override
    public Optional<Passkey> passkey(long id) {
        return database.jdbc()
                .sql("SELECT " + PASSKEY_COLUMNS + " FROM passkey WHERE id = :id")
                .param("id", id)
                .query((rs, row) -> readPasskey(rs))
                .optional();
    }

    @Override
    public Optional<Passkey> passkeyByCredential(String credentialId) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + PASSKEY_COLUMNS
                                + " FROM passkey WHERE credential_id = :credential")
                .param("credential", credentialId)
                .query((rs, row) -> readPasskey(rs))
                .optional();
    }

    @Override
    public List<Passkey> passkeys(long userId) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + PASSKEY_COLUMNS
                                + " FROM passkey WHERE user_id = :user ORDER BY id")
                .param("user", userId)
                .query((rs, row) -> readPasskey(rs))
                .list();
    }

    @Override
    public void passkeyUsed(String credentialId, long signCount, Instant at) {
        database.jdbc()
                .sql(
                        "UPDATE passkey SET sign_count = :signCount, last_used_at = :at WHERE credential_id = :credential")
                .param("signCount", signCount)
                .param("at", at.toEpochMilli())
                .param("credential", credentialId)
                .update();
    }

    @Override
    public boolean makeReady(long id, String wrappedKey) {
        return database.jdbc()
                        .sql(
                                "UPDATE passkey SET state = :ready, wrapped_key = :wrapped WHERE id = :id AND state = :pending")
                        .param("ready", PasskeyState.READY.id())
                        .param("wrapped", wrappedKey, Types.VARCHAR)
                        .param("id", id)
                        .param("pending", PasskeyState.PENDING.id())
                        .update()
                == 1;
    }

    @Override
    public boolean deletePasskey(long id, long userId) {
        return database.jdbc()
                        .sql("DELETE FROM passkey WHERE id = :id AND user_id = :user")
                        .param("id", id)
                        .param("user", userId)
                        .update()
                == 1;
    }

    @Override
    public int deletePendingBefore(Instant before) {
        return database.jdbc()
                .sql("DELETE FROM passkey WHERE state = :pending AND created_at < :before")
                .param("pending", PasskeyState.PENDING.id())
                .param("before", before.toEpochMilli())
                .update();
    }

    @Override
    public Optional<UnlockPassphrase> passphrase(long userId) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + PASSPHRASE_COLUMNS
                                + " FROM unlock_passphrase WHERE user_id = :user")
                .param("user", userId)
                .query((rs, row) -> readPassphrase(rs))
                .optional();
    }

    @Override
    public void savePassphrase(UnlockPassphrase p) {
        database.inTransaction(() -> {
            database.jdbc()
                    .sql("DELETE FROM unlock_passphrase WHERE user_id = :user")
                    .param("user", p.userId())
                    .update();
            database.jdbc()
                    .sql(
                            "INSERT INTO unlock_passphrase ("
                                    + PASSPHRASE_COLUMNS
                                    + ") VALUES (:user, :kdf, :params, :salt, "
                                    + ":wrapped, :created, :updated)")
                    .param("user", p.userId())
                    .param("kdf", KdfParameters.ARGON2ID)
                    .param("params", p.parameters().format())
                    .param("salt", p.salt())
                    .param("wrapped", p.wrappedKey())
                    .param("created", p.createdAt().toEpochMilli())
                    .param("updated", p.updatedAt().toEpochMilli())
                    .update();
            return null;
        });
    }

    @Override
    public boolean deletePassphrase(long userId) {
        return database.jdbc()
                        .sql("DELETE FROM unlock_passphrase WHERE user_id = :user")
                        .param("user", userId)
                        .update()
                == 1;
    }

    @Override
    public boolean hasUnlockMethod(long userId) {
        return database.jdbc()
                        .sql(
                                "SELECT COUNT(*) FROM app_user u WHERE u.id = :user AND (EXISTS (SELECT 1 FROM unlock_passphrase p "
                                        + "WHERE p.user_id = u.id) OR EXISTS (SELECT 1 FROM passkey k WHERE k.user_id = u.id "
                                        + "AND k.state = :ready AND k.wrapped_key IS NOT NULL))")
                        .param("user", userId)
                        .param("ready", PasskeyState.READY.id())
                        .query(Long.class)
                        .single()
                > 0;
    }

    @Override
    public boolean anyUnlockMethod() {
        return database.jdbc()
                        .sql(
                                "SELECT COUNT(*) FROM app_user u WHERE EXISTS (SELECT 1 FROM unlock_passphrase p "
                                        + "WHERE p.user_id = u.id) OR EXISTS (SELECT 1 FROM passkey k WHERE k.user_id = u.id "
                                        + "AND k.state = :ready AND k.wrapped_key IS NOT NULL)")
                        .param("ready", PasskeyState.READY.id())
                        .query(Long.class)
                        .single()
                > 0;
    }

    private static Passkey readPasskey(ResultSet rs) throws SQLException {
        String transports = rs.getString("transports");
        Set<String> t =
                transports == null || transports.isEmpty()
                        ? Set.of()
                        : new TreeSet<>(Arrays.asList(transports.split(",")));
        long lastUsed = rs.getLong("last_used_at");
        boolean neverUsed = rs.wasNull();
        return Passkey.builder(
                        rs.getLong("user_id"),
                        rs.getString("credential_id"),
                        rs.getString("public_key"))
                .id(rs.getLong("id"))
                .signCount(rs.getLong("sign_count"))
                .uvInitialized(rs.getBoolean("uv_initialized"))
                .backupEligible(rs.getBoolean("backup_eligible"))
                .backupState(rs.getBoolean("backup_state"))
                .transports(t)
                .attestationObject(rs.getString("attestation_object"))
                .clientData(rs.getString("client_data"))
                .label(rs.getString("label"))
                .state(PasskeyState.fromId(rs.getString("state")))
                .wrappedKey(rs.getString("wrapped_key"))
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .lastUsedAt(neverUsed ? null : Instant.ofEpochMilli(lastUsed))
                .build();
    }

    private static UnlockPassphrase readPassphrase(ResultSet rs) throws SQLException {
        return new UnlockPassphrase(
                rs.getLong("user_id"),
                KdfParameters.parse(rs.getString("kdf_params")),
                rs.getString("salt"),
                rs.getString("wrapped_key"),
                Instant.ofEpochMilli(rs.getLong("created_at")),
                Instant.ofEpochMilli(rs.getLong("updated_at")));
    }
}
