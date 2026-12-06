package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.cluster.ClusterState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The {@link ClusterRepository} over {@link Database#jdbc()}. */
public final class ClusterRepositoryImpl implements ClusterRepository {

    private static final String COLUMNS =
            "id, name, mode, state, server_ca, server_identity, created_by, created_at, updated_at";

    private final Database database;

    /**
     * @param database the database
     */
    public ClusterRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Cluster insert(Cluster c) {
        return database.inTransaction(() -> {
            long id =
                    database.jdbc()
                            .sql(
                                    "INSERT INTO cluster (name, mode, state, server_ca, server_identity, created_by, "
                                            + "created_at, updated_at) VALUES (:name, :mode, :state, :ca, :identity, "
                                            + ":createdBy, :created, :updated) RETURNING id")
                            .param("name", c.name())
                            .param("mode", c.mode().id())
                            .param("state", c.state().id())
                            .param("ca", c.serverCa())
                            .param("identity", c.serverIdentity())
                            .param("createdBy", c.createdBy().orElse(null), Types.BIGINT)
                            .param("created", c.createdAt().toEpochMilli())
                            .param("updated", c.updatedAt().toEpochMilli())
                            .query(Long.class)
                            .single();
            writeChildren(id, c);
            return c.toBuilder().id(id).build();
        });
    }

    @Override
    public boolean update(Cluster c) {
        return database.inTransaction(() -> {
            int rows =
                    database.jdbc()
                            .sql(
                                    "UPDATE cluster SET name = :name, server_ca = :ca, server_identity = :identity, "
                                            + "updated_at = :updated WHERE id = :id")
                            .param("name", c.name())
                            .param("ca", c.serverCa())
                            .param("identity", c.serverIdentity())
                            .param("updated", c.updatedAt().toEpochMilli())
                            .param("id", c.id())
                            .update();

            if (rows == 0) {
                return false;
            }

            database.jdbc()
                    .sql("DELETE FROM cluster_node WHERE cluster_id = :id")
                    .param("id", c.id())
                    .update();
            database.jdbc()
                    .sql("DELETE FROM cluster_address_map WHERE cluster_id = :id")
                    .param("id", c.id())
                    .update();
            writeChildren(c.id(), c);
            return true;
        });
    }

    @Override
    public boolean activate(long id, Instant at) {
        return database.jdbc()
                        .sql(
                                "UPDATE cluster SET state = :active, updated_at = :at "
                                        + "WHERE id = :id AND state = :pending")
                        .param("active", ClusterState.ACTIVE.id())
                        .param("pending", ClusterState.PENDING.id())
                        .param("at", at.toEpochMilli())
                        .param("id", id)
                        .update()
                > 0;
    }

    @Override
    public boolean delete(long id) {
        return database.jdbc().sql("DELETE FROM cluster WHERE id = :id").param("id", id).update()
                > 0;
    }

    @Override
    public Optional<Cluster> find(long id) {
        Optional<Cluster.Builder> b =
                database.jdbc()
                        .sql("SELECT " + COLUMNS + " FROM cluster WHERE id = :id")
                        .param("id", id)
                        .query((rs, row) -> read(rs))
                        .optional();
        return b.map(this::withChildren);
    }

    @Override
    public List<Cluster> list() {
        List<Cluster.Builder> rows =
                database.jdbc()
                        .sql("SELECT " + COLUMNS + " FROM cluster ORDER BY LOWER(name), id")
                        .query((rs, row) -> read(rs))
                        .list();
        List<Cluster> out = new ArrayList<>();

        for (Cluster.Builder b : rows) {
            out.add(withChildren(b));
        }

        return out;
    }

    @Override
    public List<Cluster> pendingCreatedBy(long userId) {
        List<Cluster.Builder> rows =
                database.jdbc()
                        .sql(
                                "SELECT "
                                        + COLUMNS
                                        + " FROM cluster WHERE state = :pending AND created_by = :user "
                                        + "ORDER BY created_at, id")
                        .param("pending", ClusterState.PENDING.id())
                        .param("user", userId)
                        .query((rs, row) -> read(rs))
                        .list();
        List<Cluster> out = new ArrayList<>();

        for (Cluster.Builder b : rows) {
            out.add(withChildren(b));
        }

        return out;
    }

    @Override
    public boolean nameTaken(String name, Long except) {
        return database.jdbc()
                        .sql(
                                "SELECT COUNT(*) FROM cluster WHERE LOWER(name) = :name AND id <> :except")
                        .param("name", name.toLowerCase(Locale.ROOT))
                        .param("except", except == null ? -1L : except)
                        .query(Long.class)
                        .single()
                > 0;
    }

    private void writeChildren(long id, Cluster c) {
        for (int i = 0; i < c.nodes().size(); i++) {
            database.jdbc()
                    .sql(
                            "INSERT INTO cluster_node (cluster_id, position, address) VALUES (:id, :position, :address)")
                    .param("id", id)
                    .param("position", i)
                    .param("address", c.nodes().get(i))
                    .update();
        }

        for (AddressMapping m : c.addressMap()) {
            database.jdbc()
                    .sql(
                            "INSERT INTO cluster_address_map (cluster_id, from_address, to_address) VALUES (:id, :from, :to)")
                    .param("id", id)
                    .param("from", m.from())
                    .param("to", m.to())
                    .update();
        }
    }

    private Cluster withChildren(Cluster.Builder b) {
        Cluster bare = b.build();
        List<String> nodes =
                database.jdbc()
                        .sql(
                                "SELECT address FROM cluster_node WHERE cluster_id = :id ORDER BY position")
                        .param("id", bare.id())
                        .query(String.class)
                        .list();
        List<AddressMapping> map =
                database.jdbc()
                        .sql(
                                "SELECT from_address, to_address FROM cluster_address_map WHERE cluster_id = :id ORDER BY from_address")
                        .param("id", bare.id())
                        .query((rs, row) ->
                                new AddressMapping(
                                        rs.getString("from_address"), rs.getString("to_address")))
                        .list();
        return b.nodes(nodes).addressMap(map).build();
    }

    private static Cluster.Builder read(ResultSet rs) throws SQLException {
        long createdBy = rs.getLong("created_by");
        boolean noCreator = rs.wasNull();
        return Cluster.builder()
                .id(rs.getLong("id"))
                .name(rs.getString("name"))
                .mode(ClusterMode.fromId(rs.getString("mode")))
                .state(ClusterState.fromId(rs.getString("state")))
                .serverCa(rs.getString("server_ca"))
                .serverIdentity(rs.getString("server_identity"))
                .createdBy(noCreator ? null : createdBy)
                .createdAt(Instant.ofEpochMilli(rs.getLong("created_at")))
                .updatedAt(Instant.ofEpochMilli(rs.getLong("updated_at")));
    }
}
