package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.banner.AdminLoss;
import com.ratchetrelay.ui.repository.AdminLossRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

/** The {@link AdminLossRepository} over {@link Database#jdbc()}. */
public final class AdminLossRepositoryImpl implements AdminLossRepository {

  private final Database database;

  /**
   * @param database the database
   */
  public AdminLossRepositoryImpl(Database database) {
    this.database = database;
  }

  @Override
  public void record(AdminLoss loss) {
    database
        .jdbc()
        .sql(
            """
            INSERT INTO admin_lost (user_id, cluster_id, principal, checked_at, rights_known, bootstrap_only)
            VALUES (:user, :cluster, :principal, :at, :known, :bootstrap)
            ON CONFLICT (user_id) DO UPDATE SET cluster_id = :cluster, principal = :principal,
              checked_at = :at, rights_known = :known, bootstrap_only = :bootstrap\
            """)
        .param("user", loss.userId())
        .param("cluster", loss.clusterId())
        .param("principal", loss.principal())
        .param("at", loss.checkedAt().toEpochMilli())
        .param("known", loss.rightsKnown())
        .param("bootstrap", loss.bootstrapOnly())
        .update();
  }

  @Override
  public Optional<AdminLoss> find(long userId) {
    return database
        .jdbc()
        .sql(
            """
            SELECT user_id, cluster_id, principal, checked_at, rights_known, bootstrap_only
            FROM admin_lost WHERE user_id = :user\
            """)
        .param("user", userId)
        .query((rs, row) -> read(rs))
        .optional();
  }

  @Override
  public boolean delete(long userId) {
    return database
            .jdbc()
            .sql("DELETE FROM admin_lost WHERE user_id = :user")
            .param("user", userId)
            .update()
        > 0;
  }

  private static AdminLoss read(ResultSet rs) throws SQLException {
    return AdminLoss.builder(rs.getLong("user_id"), rs.getLong("cluster_id"))
        .principal(rs.getString("principal"))
        .checkedAt(Instant.ofEpochMilli(rs.getLong("checked_at")))
        .rightsKnown(rs.getBoolean("rights_known"))
        .bootstrapOnly(rs.getBoolean("bootstrap_only"))
        .build();
  }
}
