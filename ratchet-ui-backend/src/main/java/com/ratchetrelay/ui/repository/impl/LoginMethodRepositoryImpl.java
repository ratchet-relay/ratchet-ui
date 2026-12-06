package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.repository.LoginMethodRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The {@link LoginMethodRepository} over {@link Database#jdbc()}. */
public final class LoginMethodRepositoryImpl implements LoginMethodRepository {

    private static final String COLUMNS =
            "slug, kind, display_name, client_id, client_secret, issuer, verifies_email, "
                    + "enabled";

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public LoginMethodRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public List<LoginMethod> list() {
        return database.jdbc()
                .sql("SELECT " + COLUMNS + " FROM auth_provider ORDER BY created_at, slug")
                .query((rs, row) -> read(rs))
                .list();
    }

    @Override
    public Optional<LoginMethod> find(String slug) {
        return database.jdbc()
                .sql("SELECT " + COLUMNS + " FROM auth_provider WHERE slug = :slug")
                .param("slug", slug)
                .query((rs, row) -> read(rs))
                .optional();
    }

    @Override
    public void insert(LoginMethod method, String sealedSecret, Instant now) {
        database.jdbc()
                .sql(
                        "INSERT INTO auth_provider ("
                                + COLUMNS
                                + ", created_at, updated_at) VALUES (:slug, :kind, :name, "
                                + ":clientId, :secret, :issuer, :verifies, :enabled, :now, :now)")
                .param("slug", method.slug())
                .param("kind", method.kind().id())
                .param("name", method.displayName())
                .param("clientId", method.clientId().orElse(null))
                .param("secret", sealedSecret)
                .param("issuer", method.issuer().orElse(null))
                .param("verifies", method.verifiesEmail())
                .param("enabled", method.enabled())
                .param("now", now.toEpochMilli())
                .update();
    }

    @Override
    public void update(LoginMethod method, String sealedSecret, Instant now) {
        database.jdbc()
                .sql(
                        "UPDATE auth_provider SET display_name = :name, client_id = :clientId, issuer = :issuer, "
                                + "verifies_email = :verifies, enabled = :enabled, updated_at = :now, "
                                + "client_secret = COALESCE(:secret, client_secret) WHERE slug = :slug")
                .param("name", method.displayName())
                .param("clientId", method.clientId().orElse(null))
                .param("issuer", method.issuer().orElse(null))
                .param("verifies", method.verifiesEmail())
                .param("enabled", method.enabled())
                .param("now", now.toEpochMilli())
                .param("secret", sealedSecret, Types.VARCHAR)
                .param("slug", method.slug())
                .update();
    }

    @Override
    public void delete(String slug) {
        database.jdbc()
                .sql("DELETE FROM auth_provider WHERE slug = :slug")
                .param("slug", slug)
                .update();
    }

    @Override
    public Optional<String> sealedSecret(String slug) {
        return database.jdbc()
                .sql("SELECT client_secret FROM auth_provider WHERE slug = :slug")
                .param("slug", slug)
                .query(String.class)
                .optional();
    }

    private static LoginMethod read(ResultSet rs) throws SQLException {
        return LoginMethod.builder(
                        rs.getString("slug"),
                        LoginMethodKind.fromId(rs.getString("kind")),
                        rs.getString("display_name"))
                .clientId(rs.getString("client_id"))
                .issuer(rs.getString("issuer"))
                .verifiesEmail(rs.getBoolean("verifies_email"))
                .enabled(rs.getBoolean("enabled"))
                .hasClientSecret(rs.getString("client_secret") != null)
                .build();
    }
}
