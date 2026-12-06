package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.AuditRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The {@link AuditRepository} over {@link Database#jdbc()}. */
public final class AuditRepositoryImpl implements AuditRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<TreeMap<String, String>> DETAILS = new TypeReference<>() {};
    private static final int MAX_ERROR = 1000;

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public AuditRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public List<AuditEvent> find(AuditQuery query) {
        StringBuilder sql =
                new StringBuilder(
                        "SELECT id, occurred_at, user_id, client_address, action, target, "
                                + "outcome, error, details, cluster_id, principal FROM audit_event WHERE 1 = 1");
        Map<String, Object> params = new LinkedHashMap<>();
        query.userId()
                .ifPresent(v -> {
                    sql.append(" AND user_id = :user");
                    params.put("user", v);
                });
        query.clusterId()
                .ifPresent(v -> {
                    sql.append(" AND cluster_id = :cluster");
                    params.put("cluster", v);
                });
        query.action()
                .ifPresent(v -> {
                    if (v.endsWith(".")) {
                        sql.append(" AND action LIKE :action");
                        params.put("action", v.replace("%", "").replace("_", "") + "%");
                    } else {
                        sql.append(" AND action = :action");
                        params.put("action", v);
                    }
                });
        query.outcome()
                .ifPresent(v -> {
                    sql.append(" AND outcome = :outcome");
                    params.put("outcome", v.id());
                });
        query.from()
                .ifPresent(v -> {
                    sql.append(" AND occurred_at >= :from");
                    params.put("from", v.toEpochMilli());
                });
        query.to()
                .ifPresent(v -> {
                    sql.append(" AND occurred_at < :to");
                    params.put("to", v.toEpochMilli());
                });
        query.beforeId()
                .ifPresent(v -> {
                    sql.append(" AND id < :before");
                    params.put("before", v);
                });
        sql.append(" ORDER BY id DESC LIMIT ").append(query.limit());
        JdbcClient.StatementSpec statement = database.jdbc().sql(sql.toString());

        for (Map.Entry<String, Object> p : params.entrySet()) {
            statement = statement.param(p.getKey(), p.getValue());
        }

        return statement.query((rs, row) -> read(rs)).list();
    }

    @Override
    public int deleteBefore(Instant cut) {
        return database.jdbc()
                .sql("DELETE FROM audit_event WHERE occurred_at < :cut")
                .param("cut", cut.toEpochMilli())
                .update();
    }

    @Override
    public void insert(AuditEvent e) {
        String error =
                e.error()
                        .map(s -> s.length() > MAX_ERROR ? s.substring(0, MAX_ERROR) : s)
                        .orElse(null);
        database.jdbc()
                .sql(
                        "INSERT INTO audit_event (occurred_at, user_id, client_address, action, target, outcome, error, "
                                + "details, cluster_id, principal) VALUES (:at, :user, :client, :action, :target, :outcome, :error, "
                                + ":details, :cluster, :principal)")
                .param("at", e.at().orElseThrow().toEpochMilli())
                .param("user", e.userId().orElse(null))
                .param("client", e.client().orElse(null))
                .param("action", e.action())
                .param("target", e.target().orElse(null))
                .param("outcome", e.outcome().id())
                .param("error", error)
                .param(
                        "details",
                        e.details().isEmpty() ? null : JSON.writeValueAsString(e.details()))
                .param("cluster", e.clusterId().orElse(null))
                .param("principal", e.principal().orElse(null))
                .update();
    }

    private static AuditEvent read(ResultSet rs) throws SQLException {
        long user = rs.getLong("user_id");
        boolean noUser = rs.wasNull();
        AuditEvent.Builder b =
                AuditEvent.builder(
                                rs.getString("action"),
                                AuditOutcome.fromId(rs.getString("outcome")))
                        .userId(noUser ? null : user)
                        .client(rs.getString("client_address"))
                        .target(rs.getString("target"))
                        .error(rs.getString("error"))
                        .principal(rs.getString("principal"));
        long cluster = rs.getLong("cluster_id");

        if (!rs.wasNull()) {
            b.clusterId(cluster);
        }

        String details = rs.getString("details");

        if (details != null) {
            for (Map.Entry<String, String> d : JSON.readValue(details, DETAILS).entrySet()) {
                b.detail(d.getKey(), d.getValue());
            }
        }

        return b.build()
                .completed(
                        rs.getLong("id"),
                        Instant.ofEpochMilli(rs.getLong("occurred_at")),
                        null,
                        null);
    }
}
