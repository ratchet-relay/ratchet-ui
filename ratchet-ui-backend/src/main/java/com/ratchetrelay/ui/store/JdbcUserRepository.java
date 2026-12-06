package com.ratchetrelay.ui.store;

import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.LocalCredential;
import com.ratchetrelay.ui.user.UserLogin;
import com.ratchetrelay.ui.user.UserState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The {@link UserRepository} over {@link Database#jdbc()}. */
public final class JdbcUserRepository implements UserRepository {

    private static final String USER_COLUMNS = "id, display_name, email, email_verified, state, created_at, "
        + "approved_by, approved_at, last_sign_in_at";

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public JdbcUserRepository(Database database) {
        this.database = database;
    }

    @Override
    public boolean any() {
        return database.isOpen()
            && database.jdbc().sql("SELECT id FROM app_user LIMIT 1").query(Long.class).optional().isPresent();
    }

    @Override
    public Optional<AppUser> find(long id) {
        return database.jdbc().sql("SELECT " + USER_COLUMNS + " FROM app_user WHERE id = :id")
            .param("id", id)
            .query((rs, row) -> readUser(rs))
            .optional();
    }

    @Override
    public Optional<AppUser> findByLogin(String provider, String subject) {
        return database.jdbc()
            .sql("SELECT " + prefixed("u") + " FROM app_user u JOIN user_login l ON l.user_id = u.id "
                + "WHERE l.provider = :provider AND l.subject = :subject")
            .param("provider", provider)
            .param("subject", subject)
            .query((rs, row) -> readUser(rs))
            .optional();
    }

    @Override
    public Optional<AppUser> findByVerifiedEmail(String email) {
        return database.jdbc()
            .sql("SELECT " + USER_COLUMNS + " FROM app_user WHERE email = :email AND email_verified")
            .param("email", email)
            .query((rs, row) -> readUser(rs))
            .optional();
    }

    @Override
    public Optional<LocalCredential> findCredential(String userName) {
        return database.jdbc()
            .sql("SELECT user_id, user_name, password_hash, must_change FROM local_credential "
                + "WHERE user_name = :name")
            .param("name", userName)
            .query((rs, row) -> new LocalCredential(rs.getLong("user_id"), rs.getString("user_name"),
                rs.getString("password_hash"), rs.getBoolean("must_change")))
            .optional();
    }

    @Override
    public Optional<String> localUserName(long userId) {
        return database.jdbc().sql("SELECT user_name FROM local_credential WHERE user_id = :id")
            .param("id", userId)
            .query(String.class)
            .optional();
    }

    @Override
    public List<UserLogin> logins(long userId) {
        return database.jdbc()
            .sql("SELECT user_id, method, provider, subject, created_at, last_used_at FROM user_login "
                + "WHERE user_id = :id ORDER BY id")
            .param("id", userId)
            .query((rs, row) -> UserLogin.builder(rs.getLong("user_id"), rs.getString("method"),
                    rs.getString("provider"), rs.getString("subject"))
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .lastUsedAt(instant(rs, "last_used_at"))
                .build())
            .list();
    }

    @Override
    public AppUser create(String displayName, String email, boolean emailVerified, UserState state, Instant at) {
        // RETURNING runs on SQLite (3.35+) and PostgreSQL alike.
        long id = database.jdbc()
            .sql("INSERT INTO app_user (display_name, email, email_verified, state, created_at) "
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
            .sql("INSERT INTO user_login (user_id, method, provider, subject, created_at, last_used_at) "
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
            .sql("INSERT INTO local_credential (user_id, user_name, password_hash, must_change, updated_at) "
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
            .sql("UPDATE local_credential SET password_hash = :hash, updated_at = :at WHERE user_id = :user")
            .param("hash", passwordHash)
            .param("at", at.toEpochMilli())
            .param("user", userId)
            .update();
    }

    @Override
    public void updateProfile(long id, String displayName, String email, boolean emailVerified) {
        database.jdbc()
            .sql("UPDATE app_user SET display_name = :name, email = :email, email_verified = :verified "
                + "WHERE id = :id")
            .param("name", displayName)
            .param("email", email, Types.VARCHAR)
            .param("verified", email != null && emailVerified)
            .param("id", id)
            .update();
    }

    @Override
    public void signedIn(long id, Instant at) {
        database.jdbc().sql("UPDATE app_user SET last_sign_in_at = :at WHERE id = :id")
            .param("at", at.toEpochMilli())
            .param("id", id)
            .update();
    }

    @Override
    public void loginUsed(String provider, String subject, Instant at) {
        database.jdbc()
            .sql("UPDATE user_login SET last_used_at = :at WHERE provider = :provider AND subject = :subject")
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
        return AppUser.builder(rs.getLong("id"), rs.getString("display_name"), UserState.fromId(rs.getString("state")))
            .email(rs.getString("email"), rs.getBoolean("email_verified"))
            .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
            .approved(noApprover ? null : approvedBy, instant(rs, "approved_at"))
            .lastSignInAt(instant(rs, "last_sign_in_at"))
            .build();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        long v = rs.getLong(column);
        return rs.wasNull() ? null : Instant.ofEpochMilli(v);
    }
}
