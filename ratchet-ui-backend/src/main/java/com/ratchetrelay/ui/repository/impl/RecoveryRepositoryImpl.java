package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The {@link RecoveryRepository} over {@link Database#jdbc()}. */
public final class RecoveryRepositoryImpl implements RecoveryRepository {

  private final Database database;

  /**
   * @param database the database
   */
  public RecoveryRepositoryImpl(Database database) {
    this.database = database;
  }

  @Override
  public RecoveryRun start(Instant at) {
    long id =
        database
            .jdbc()
            .sql("INSERT INTO recovery_run (started_at) VALUES (:at) RETURNING id")
            .param("at", at.toEpochMilli())
            .query(Long.class)
            .single();
    return find(id).orElseThrow();
  }

  @Override
  public Optional<RecoveryRun> find(long id) {
    return database
        .jdbc()
        .sql(
            """
            SELECT id, started_at, finished_at, claimed_user_id, cleared, cleared_user_ids,
                client_address
            FROM recovery_run WHERE id = :id\
            """)
        .param("id", id)
        .query((rs, row) -> readRun(rs))
        .optional();
  }

  @Override
  public boolean claim(long runId, long userId) {
    return database
            .jdbc()
            .sql(
                """
                UPDATE recovery_run SET claimed_user_id = :user
                WHERE id = :id AND finished_at IS NULL
                    AND (claimed_user_id IS NULL OR claimed_user_id = :user)\
                """)
            .param("user", userId)
            .param("id", runId)
            .update()
        == 1;
  }

  @Override
  public boolean finish(long id, Instant at, String clientAddress, List<Long> clearedUserIds) {
    Long[] cleared = clearedUserIds == null ? new Long[0] : clearedUserIds.toArray(new Long[0]);
    return database
            .jdbc()
            .sql(
                """
                UPDATE recovery_run SET finished_at = :at, client_address = :client,
                    cleared = :cleared, cleared_user_ids = :ids
                WHERE id = :id AND finished_at IS NULL\
                """)
            .param("at", at.toEpochMilli())
            .param("client", clientAddress, Types.VARCHAR)
            .param("cleared", clearedUserIds != null)
            .param("ids", cleared)
            .param("id", id)
            .update()
        == 1;
  }

  @Override
  public List<RecoveryRun> unseen(long userId) {
    return database
        .jdbc()
        .sql(
            """
            SELECT r.id, r.started_at, r.finished_at, r.claimed_user_id, r.cleared,
                r.cleared_user_ids, r.client_address
            FROM recovery_run r
            WHERE r.claimed_user_id IS DISTINCT FROM :user
                AND NOT EXISTS (
                    SELECT 1 FROM recovery_seen s WHERE s.run_id = r.id AND s.user_id = :user)
            ORDER BY r.id\
            """)
        .param("user", userId)
        .query((rs, row) -> readRun(rs))
        .list();
  }

  @Override
  public boolean markSeen(long runId, long userId, Instant at) {
    if (find(runId).isEmpty()) {
      return false;
    }

    database
        .jdbc()
        .sql(
            """
            INSERT INTO recovery_seen (run_id, user_id, seen_at) VALUES (:run, :user, :at)
            ON CONFLICT (run_id, user_id) DO NOTHING\
            """)
        .param("run", runId)
        .param("user", userId)
        .param("at", at.toEpochMilli())
        .update();
    return true;
  }

  @Override
  public List<RecoverySummary.Admin> admins() {
    Map<Long, AdminRows> byUser = new LinkedHashMap<>();
    database
        .jdbc()
        .sql(
            """
            SELECT u.id AS user_id, u.display_name, u.state, c.id AS cluster_id,
                c.name AS cluster_name, uc.rights_checked_at
            FROM user_cert uc
            JOIN app_user u ON u.id = uc.user_id
            JOIN cluster c ON c.id = uc.cluster_id
            WHERE uc.admin_all
            ORDER BY u.id, c.id\
            """)
        .query(rs -> {
          AdminRows admin = byUser.computeIfAbsent(rs.getLong("user_id"), id -> new AdminRows());
          admin.add(rs);
        });
    List<RecoverySummary.Admin> out = new ArrayList<>();

    for (Map.Entry<Long, AdminRows> e : byUser.entrySet()) {
      AdminRows a = e.getValue();
      out.add(new RecoverySummary.Admin(e.getKey(), a.displayName, a.state, a.clusters));
    }

    return out;
  }

  private static RecoveryRun readRun(ResultSet rs) throws SQLException {
    long finished = rs.getLong("finished_at");
    Instant finishedAt = rs.wasNull() ? null : Instant.ofEpochMilli(finished);
    long claimed = rs.getLong("claimed_user_id");
    Long claimedUserId = rs.wasNull() ? null : claimed;
    return new RecoveryRun(
        rs.getLong("id"),
        Instant.ofEpochMilli(rs.getLong("started_at")),
        finishedAt,
        claimedUserId,
        rs.getBoolean("cleared"),
        ids(rs.getArray("cleared_user_ids")),
        rs.getString("client_address"));
  }

  private static List<Long> ids(Array array) throws SQLException {
    List<Long> out = new ArrayList<>();

    for (Object id : (Object[]) array.getArray()) {
      out.add(((Number) id).longValue());
    }

    return out;
  }

  /** One admin's rows, gathered. */
  private static final class AdminRows {

    private final List<RecoverySummary.AdminCluster> clusters = new ArrayList<>();
    private String displayName;
    private UserState state;

    void add(ResultSet rs) throws SQLException {
      displayName = rs.getString("display_name");
      state = UserState.fromId(rs.getString("state"));
      long proved = rs.getLong("rights_checked_at");
      Instant provedAt = rs.wasNull() ? null : Instant.ofEpochMilli(proved);
      clusters.add(
          new RecoverySummary.AdminCluster(
              rs.getLong("cluster_id"), rs.getString("cluster_name"), provedAt));
    }
  }
}
