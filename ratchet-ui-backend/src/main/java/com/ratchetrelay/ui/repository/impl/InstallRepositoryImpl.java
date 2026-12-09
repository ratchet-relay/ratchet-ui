package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.repository.InstallRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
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
    return database
        .jdbc()
        .sql(
            """
            SELECT state, step_done, created_at, public_url, master_key_id, key_check,
                first_user_id, setup_started_at
            FROM install WHERE id = 1\
            """)
        .query((rs, row) -> read(rs))
        .optional();
  }

  @Override
  public Install createIfMissing(String stepDone, Instant createdAt) {
    Optional<Install> existing = find();

    if (existing.isPresent()) {
      return existing.get();
    }

    database
        .jdbc()
        .sql(
            """
            INSERT INTO install (id, state, step_done, created_at)
            VALUES (1, :state, :step, :created)
            ON CONFLICT (id) DO NOTHING\
            """)
        .param("state", InstallState.SETUP.name())
        .param("step", stepDone)
        .param("created", createdAt.toEpochMilli())
        .update();
    return find().orElseThrow();
  }

  @Override
  public void publicUrl(String publicUrl) {
    database
        .jdbc()
        .sql("UPDATE install SET public_url = :url WHERE id = 1")
        .param("url", publicUrl)
        .update();
  }

  @Override
  public void stepDone(String stepDone) {
    database
        .jdbc()
        .sql("UPDATE install SET step_done = :step WHERE id = 1")
        .param("step", stepDone)
        .update();
  }

  @Override
  public void masterKey(String stepDone, String masterKeyId, String keyCheck) {
    database
        .jdbc()
        .sql(
            "UPDATE install SET step_done = :step, master_key_id = :id, key_check = :check WHERE id = 1")
        .param("step", stepDone)
        .param("id", masterKeyId)
        .param("check", keyCheck)
        .update();
  }

  @Override
  public String setupToken(String candidate) {
    database
        .jdbc()
        .sql("UPDATE install SET setup_token = :token WHERE id = 1 AND setup_token IS NULL")
        .param("token", candidate)
        .update();
    return database
        .jdbc()
        .sql("SELECT setup_token FROM install WHERE id = 1")
        .query(String.class)
        .single();
  }

  @Override
  public void setupStarted(Instant at) {
    database
        .jdbc()
        .sql(
            """
            UPDATE install SET setup_started_at = :at
            WHERE id = 1 AND setup_started_at IS NULL\
            """)
        .param("at", at.toEpochMilli())
        .update();
  }

  @Override
  public boolean claimFirstUser(long userId) {
    return database
            .jdbc()
            .sql(
                """
                UPDATE install SET first_user_id = :user
                WHERE id = 1 AND first_user_id IS NULL\
                """)
            .param("user", userId)
            .update()
        > 0;
  }

  @Override
  public boolean moveFirstUser(long userId) {
    return database
            .jdbc()
            .sql(
                """
                UPDATE install SET first_user_id = :user
                WHERE id = 1 AND state = :cluster AND first_user_id IS DISTINCT FROM :user\
                """)
            .param("user", userId)
            .param("cluster", InstallState.CLUSTER.name())
            .update()
        > 0;
  }

  @Override
  public boolean endSetupMode() {
    return database
            .jdbc()
            .sql(
                """
                UPDATE install SET state = :cluster, setup_token = NULL
                WHERE id = 1 AND state = :setup\
                """)
            .param("cluster", InstallState.CLUSTER.name())
            .param("setup", InstallState.SETUP.name())
            .update()
        > 0;
  }

  @Override
  public boolean finish() {
    return database
            .jdbc()
            .sql(
                """
                UPDATE install SET state = :done, step_done = :step
                WHERE id = 1 AND state = :cluster\
                """)
            .param("done", InstallState.DONE.name())
            .param("step", "UNLOCK")
            .param("cluster", InstallState.CLUSTER.name())
            .update()
        > 0;
  }

  private static Install read(ResultSet rs) throws SQLException {
    Long setupStarted = rs.getObject("setup_started_at", Long.class);
    return new Install(
        InstallState.valueOf(rs.getString("state")),
        rs.getString("step_done"),
        Instant.ofEpochMilli(rs.getLong("created_at")),
        rs.getString("public_url"),
        rs.getString("master_key_id"),
        rs.getString("key_check"),
        rs.getObject("first_user_id", Long.class),
        setupStarted == null ? null : Instant.ofEpochMilli(setupStarted));
  }
}
