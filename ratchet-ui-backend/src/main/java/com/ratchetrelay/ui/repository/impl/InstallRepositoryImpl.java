package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.repository.InstallRepository;
import java.time.Instant;
import java.util.Optional;

/** The {@link InstallRepository} over {@link Database#jdbc()}. */
public final class InstallRepositoryImpl implements InstallRepository {

    private final Database database;

    /**
     * @param database the database
     */
    public InstallRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Optional<Install> find() {
        return database.jdbc()
                .sql(
                        "SELECT state, step_done, created_at, public_url, master_key_id, key_check "
                                + "FROM install WHERE id = 1")
                .query((rs, row) ->
                        new Install(
                                InstallState.valueOf(rs.getString("state")),
                                rs.getString("step_done"),
                                Instant.ofEpochMilli(rs.getLong("created_at")),
                                rs.getString("public_url"),
                                rs.getString("master_key_id"),
                                rs.getString("key_check")))
                .optional();
    }

    @Override
    public Install createIfMissing(String stepDone, Instant createdAt) {
        Optional<Install> existing = find();

        if (existing.isPresent()) {
            return existing.get();
        }

        database.jdbc()
                .sql(
                        "INSERT INTO install (id, state, step_done, created_at) VALUES (1, :state, :step, :created)")
                .param("state", InstallState.SETUP.name())
                .param("step", stepDone)
                .param("created", createdAt.toEpochMilli())
                .update();
        return find().orElseThrow();
    }

    @Override
    public void publicUrl(String publicUrl) {
        database.jdbc()
                .sql("UPDATE install SET public_url = :url WHERE id = 1")
                .param("url", publicUrl)
                .update();
    }

    @Override
    public void stepDone(String stepDone) {
        database.jdbc()
                .sql("UPDATE install SET step_done = :step WHERE id = 1")
                .param("step", stepDone)
                .update();
    }

    @Override
    public void masterKey(String stepDone, String masterKeyId, String keyCheck) {
        database.jdbc()
                .sql(
                        "UPDATE install SET step_done = :step, master_key_id = :id, key_check = :check WHERE id = 1")
                .param("step", stepDone)
                .param("id", masterKeyId)
                .param("check", keyCheck)
                .update();
    }

    @Override
    public boolean finish() {
        return database.jdbc()
                        .sql(
                                "UPDATE install SET state = :done, step_done = :step "
                                        + "WHERE id = 1 AND state = :setup")
                        .param("done", InstallState.DONE.name())
                        .param("step", "FIRST_CLUSTER")
                        .param("setup", InstallState.SETUP.name())
                        .update()
                > 0;
    }
}
