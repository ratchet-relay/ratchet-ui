package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

/** The {@link EmailTokenRepository} over {@link Database#jdbc()}. */
public final class EmailTokenRepositoryImpl implements EmailTokenRepository {

    private static final String COLUMNS = "id, user_id, purpose, email, expires_at";

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public EmailTokenRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public void replace(
            long userId,
            EmailTokenPurpose purpose,
            String tokenHash,
            String email,
            Instant at,
            Instant expiresAt) {
        database.inTransaction(() -> {
            deleteAll(userId, purpose);
            database.jdbc()
                    .sql(
                            "INSERT INTO email_token (user_id, purpose, token_hash, email, created_at, expires_at) "
                                    + "VALUES (:user, :purpose, :hash, :email, :at, :expires)")
                    .param("user", userId)
                    .param("purpose", purpose.id())
                    .param("hash", tokenHash)
                    .param("email", email)
                    .param("at", at.toEpochMilli())
                    .param("expires", expiresAt.toEpochMilli())
                    .update();
            return null;
        });
    }

    @Override
    public Optional<EmailToken> find(String tokenHash, EmailTokenPurpose purpose, Instant now) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM email_token WHERE token_hash = :hash AND purpose = :purpose "
                                + "AND expires_at > :now")
                .param("hash", tokenHash)
                .param("purpose", purpose.id())
                .param("now", now.toEpochMilli())
                .query((rs, row) -> read(rs))
                .optional();
    }

    @Override
    public Optional<EmailToken> latest(long userId, EmailTokenPurpose purpose, Instant now) {
        return database.jdbc()
                .sql(
                        "SELECT "
                                + COLUMNS
                                + " FROM email_token WHERE user_id = :user AND purpose = :purpose "
                                + "AND expires_at > :now ORDER BY id DESC LIMIT 1")
                .param("user", userId)
                .param("purpose", purpose.id())
                .param("now", now.toEpochMilli())
                .query((rs, row) -> read(rs))
                .optional();
    }

    @Override
    public boolean delete(long id) {
        return database.jdbc()
                        .sql("DELETE FROM email_token WHERE id = :id")
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public void deleteAll(long userId, EmailTokenPurpose purpose) {
        database.jdbc()
                .sql("DELETE FROM email_token WHERE user_id = :user AND purpose = :purpose")
                .param("user", userId)
                .param("purpose", purpose.id())
                .update();
    }

    @Override
    public int deleteExpired(Instant now) {
        return database.jdbc()
                .sql("DELETE FROM email_token WHERE expires_at <= :now")
                .param("now", now.toEpochMilli())
                .update();
    }

    private static EmailToken read(ResultSet rs) throws SQLException {
        return new EmailToken(
                rs.getLong("id"),
                rs.getLong("user_id"),
                EmailTokenPurpose.fromId(rs.getString("purpose")),
                rs.getString("email"),
                Instant.ofEpochMilli(rs.getLong("expires_at")));
    }
}
