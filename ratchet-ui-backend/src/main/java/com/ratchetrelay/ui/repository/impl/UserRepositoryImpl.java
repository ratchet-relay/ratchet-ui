package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.model.user.UserLogin;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The {@link UserRepository} over {@link Database#jdbc()}. */
public final class UserRepositoryImpl implements UserRepository {

    private static final String USER_COLUMNS =
            "id, display_name, email, email_verified, state, created_at, "
                    + "approved_by, approved_at, last_sign_in_at, session_version";

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public UserRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public boolean any() {
        return database.isOpen()
                && database.jdbc()
                        .sql("SELECT id FROM app_user LIMIT 1")
                        .query(Long.class)
                        .optional()
                        .isPresent();
    }

    @Override
    public Optional<AppUser> find(long id) {
        return database.jdbc()
                .sql("SELECT " + USER_COLUMNS + " FROM app_user WHERE id = :id")
                .param("id", id)
                .query((rs, row) -> readUser(rs))
                .optional();
    }

    @Override
    public Optional<AppUser> findByLogin(String provider, String subject) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + prefixed("u")
                                + " FROM app_user u JOIN user_login l ON l.user_id = u.id "
                                + "WHERE l.provider = :provider AND l.subject = :subject")
                .param("provider", provider)
                .param("subject", subject)
                .query((rs, row) -> readUser(rs))
                .optional();
    }

    @Override
    public Optional<AppUser> findByVerifiedEmail(String email) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + USER_COLUMNS
                                + " FROM app_user WHERE email = :email AND email_verified")
                .param("email", email)
                .query((rs, row) -> readUser(rs))
                .optional();
    }

    @Override
    public Optional<AppUser> findByEmail(String email) {
        return database.jdbc()
                .sql("SELECT " + USER_COLUMNS + " FROM app_user WHERE email = :email")
                .param("email", email)
                .query((rs, row) -> readUser(rs))
                .optional();
    }

    @Override
    public List<AppUser> list(UserState state, Long afterId, int limit) {
        StringBuilder sql =
                new StringBuilder("SELECT " + USER_COLUMNS + " FROM app_user WHERE id > :after");

        if (state != null) {
            sql.append(" AND state = :state");
        }

        sql.append(" ORDER BY id LIMIT ").append(Math.max(1, limit));
        JdbcClient.StatementSpec statement =
                database.jdbc().sql(sql.toString()).param("after", afterId == null ? 0L : afterId);

        if (state != null) {
            statement = statement.param("state", state.id());
        }

        return statement.query((rs, row) -> readUser(rs)).list();
    }

    @Override
    public int count(UserState state) {
        return database.jdbc()
                .sql("SELECT COUNT(*) FROM app_user WHERE state = :state")
                .param("state", state.id())
                .query(Long.class)
                .single()
                .intValue();
    }

    @Override
    public Map<Long, String> displayNames(Collection<Long> ids) {
        Map<Long, String> out = new HashMap<>();

        if (ids.isEmpty()) {
            return out;
        }

        database.jdbc()
                .sql("SELECT id, display_name FROM app_user WHERE id IN (:ids)")
                .param("ids", new ArrayList<>(new HashSet<>(ids)))
                .query(
                        (RowCallbackHandler)
                                rs -> out.put(rs.getLong("id"), rs.getString("display_name")));
        return out;
    }

    @Override
    public Optional<LocalCredential> findCredential(String userName) {
        return database.jdbc()
                .sql(
                        "SELECT user_id, user_name, password_hash, must_change FROM local_credential "
                                + "WHERE user_name = :name")
                .param("name", userName)
                .query((rs, row) ->
                        new LocalCredential(
                                rs.getLong("user_id"),
                                rs.getString("user_name"),
                                rs.getString("password_hash"),
                                rs.getBoolean("must_change")))
                .optional();
    }

    @Override
    public Optional<String> localUserName(long userId) {
        return database.jdbc()
                .sql("SELECT user_name FROM local_credential WHERE user_id = :id")
                .param("id", userId)
                .query(String.class)
                .optional();
    }

    @Override
    public List<UserLogin> logins(long userId) {
        return database.jdbc()
                .sql(
                        "SELECT user_id, method, provider, subject, created_at, last_used_at FROM user_login "
                                + "WHERE user_id = :id ORDER BY id")
                .param("id", userId)
                .query((rs, row) ->
                        UserLogin.builder(
                                        rs.getLong("user_id"),
                                        rs.getString("method"),
                                        rs.getString("provider"),
                                        rs.getString("subject"))
                                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                                .lastUsedAt(instant(rs, "last_used_at"))
                                .build())
                .list();
    }

    @Override
    public AppUser create(
            String displayName, String email, boolean emailVerified, UserState state, Instant at) {
        // RETURNING runs on SQLite (3.35+) and PostgreSQL alike.
        long id =
                database.jdbc()
                        .sql(
                                "INSERT INTO app_user (display_name, email, email_verified, state, created_at) "
                                        + "VALUES (:name, :email, :verified, :state, :at) RETURNING id")
                        .param("name", displayName)
                        .param("email", email, Types.VARCHAR)
                        .param("verified", email != null && emailVerified)
                        .param("state", state.id())
                        .param("at", at.toEpochMilli())
                        .query(Long.class)
                        .single();
        return find(id).orElseThrow();
    }

    @Override
    public void addLogin(long userId, String method, String provider, String subject, Instant at) {
        database.jdbc()
                .sql(
                        "INSERT INTO user_login (user_id, method, provider, subject, created_at, last_used_at) "
                                + "VALUES (:user, :method, :provider, :subject, :at, :at)")
                .param("user", userId)
                .param("method", method)
                .param("provider", provider)
                .param("subject", subject)
                .param("at", at.toEpochMilli())
                .update();
    }

    @Override
    public void addCredential(long userId, String userName, String passwordHash, Instant at) {
        database.jdbc()
                .sql(
                        "INSERT INTO local_credential (user_id, user_name, password_hash, must_change, updated_at) "
                                + "VALUES (:user, :name, :hash, :mustChange, :at)")
                .param("user", userId)
                .param("name", userName)
                .param("hash", passwordHash)
                .param("mustChange", false)
                .param("at", at.toEpochMilli())
                .update();
    }

    @Override
    public void setPasswordHash(long userId, String passwordHash, Instant at) {
        database.jdbc()
                .sql(
                        "UPDATE local_credential SET password_hash = :hash, updated_at = :at WHERE user_id = :user")
                .param("hash", passwordHash)
                .param("at", at.toEpochMilli())
                .param("user", userId)
                .update();
    }

    @Override
    public boolean setPassword(long userId, String passwordHash, boolean mustChange, Instant at) {
        database.jdbc()
                .sql("DELETE FROM email_token WHERE user_id = :user AND purpose = :reset")
                .param("user", userId)
                .param("reset", EmailTokenPurpose.RESET.id())
                .update();
        return database.jdbc()
                        .sql(
                                "UPDATE local_credential SET password_hash = :hash, must_change = :mustChange, updated_at = :at "
                                        + "WHERE user_id = :user")
                        .param("hash", passwordHash)
                        .param("mustChange", mustChange)
                        .param("at", at.toEpochMilli())
                        .param("user", userId)
                        .update()
                == 1;
    }

    @Override
    public int bumpSessionVersion(long userId) {
        database.jdbc()
                .sql("UPDATE app_user SET session_version = session_version + 1 WHERE id = :id")
                .param("id", userId)
                .update();
        return database.jdbc()
                .sql("SELECT session_version FROM app_user WHERE id = :id")
                .param("id", userId)
                .query(Integer.class)
                .single();
    }

    @Override
    public boolean mustChangePassword(long userId) {
        return database.jdbc()
                .sql("SELECT must_change FROM local_credential WHERE user_id = :user")
                .param("user", userId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    @Override
    public boolean activate(long id, UserState from, long by, Instant at) {
        return database.jdbc()
                        .sql(
                                "UPDATE app_user SET state = :active, approved_by = COALESCE(approved_by, :by), "
                                        + "approved_at = COALESCE(approved_at, :at) WHERE id = :id AND state = :from")
                        .param("active", UserState.ACTIVE.id())
                        .param("by", by)
                        .param("at", at.toEpochMilli())
                        .param("id", id)
                        .param("from", from.id())
                        .update()
                == 1;
    }

    @Override
    public boolean disable(long id) {
        return database.jdbc()
                        .sql(
                                "UPDATE app_user SET state = :disabled WHERE id = :id AND state <> :disabled")
                        .param("disabled", UserState.DISABLED.id())
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public boolean deletePending(long id) {
        // One statement, so a user approved meanwhile is not deleted. Logins and the local account
        // go by
        // ON DELETE CASCADE (foreign keys are on for SQLite connections too, see DatabaseImpl).
        return database.jdbc()
                        .sql("DELETE FROM app_user WHERE id = :id AND state = :pending")
                        .param("id", id)
                        .param("pending", UserState.PENDING.id())
                        .update()
                == 1;
    }

    @Override
    public void updateProfile(long id, String displayName, String email, boolean emailVerified) {
        database.jdbc()
                .sql(
                        "UPDATE app_user SET display_name = :name, email = :email, email_verified = :verified "
                                + "WHERE id = :id")
                .param("name", displayName)
                .param("email", email, Types.VARCHAR)
                .param("verified", email != null && emailVerified)
                .param("id", id)
                .update();
    }

    @Override
    public void signedIn(long id, Instant at) {
        database.jdbc()
                .sql("UPDATE app_user SET last_sign_in_at = :at WHERE id = :id")
                .param("at", at.toEpochMilli())
                .param("id", id)
                .update();
    }

    @Override
    public void loginUsed(String provider, String subject, Instant at) {
        database.jdbc()
                .sql(
                        "UPDATE user_login SET last_used_at = :at WHERE provider = :provider AND subject = :subject")
                .param("at", at.toEpochMilli())
                .param("provider", provider)
                .param("subject", subject)
                .update();
    }

    private static String prefixed(String alias) {
        return alias + "." + USER_COLUMNS.replace(", ", ", " + alias + ".");
    }

    private static AppUser readUser(ResultSet rs) throws SQLException {
        long approvedBy = rs.getLong("approved_by");
        boolean noApprover = rs.wasNull();
        return AppUser.builder(
                        rs.getLong("id"),
                        rs.getString("display_name"),
                        UserState.fromId(rs.getString("state")))
                .email(rs.getString("email"), rs.getBoolean("email_verified"))
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .approved(noApprover ? null : approvedBy, instant(rs, "approved_at"))
                .lastSignInAt(instant(rs, "last_sign_in_at"))
                .sessionVersion(rs.getInt("session_version"))
                .build();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        long v = rs.getLong(column);
        return rs.wasNull() ? null : Instant.ofEpochMilli(v);
    }
}
