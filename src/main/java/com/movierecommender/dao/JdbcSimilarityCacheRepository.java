package com.movierecommender.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

public final class JdbcSimilarityCacheRepository implements SimilarityCacheRepository {

    private static final int CHUNK = 1000;

    private final Database database;

    public JdbcSimilarityCacheRepository(Database database) {
        this.database = database;
    }

    @Override
    public void replaceActive(String metric, String fingerprint, long snapshotRevision, List<Neighbour> rows) {
        database.inTransaction("save similarity cache", c -> {
            long versionId = insertVersion(c, metric, fingerprint, snapshotRevision);
            insertRows(c, versionId, rows);
            deleteOldVersions(c, metric, fingerprint, versionId);
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE similarity_cache_versions SET active = TRUE WHERE version_id = ?")) {
                ps.setLong(1, versionId);
                ps.executeUpdate();
            }
            // Only the changes after the snapshot we used are still pending.
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE data_state SET changes_since_cache = GREATEST(ratings_revision - ?, 0) WHERE id = 1")) {
                ps.setLong(1, snapshotRevision);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public Optional<CachedVersion> loadActive(String metric, String fingerprint) {
        // one snapshot, so a refresh that commits meanwhile cannot take the rows away
        return database.inSnapshot("load similarity cache", c -> {
            long versionId;
            long revision;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT version_id, snapshot_revision FROM similarity_cache_versions "
                            + "WHERE metric = ? AND config_fingerprint = ? AND active = TRUE")) {
                ps.setString(1, metric);
                ps.setString(2, fingerprint);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.<CachedVersion>empty();
                    }
                    versionId = rs.getLong(1);
                    revision = rs.getLong(2);
                }
            }
            Map<Integer, List<Neighbour>> neighbours = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT movie_id, neighbour_id, similarity, overlap FROM item_similarities "
                            + "WHERE version_id = ? ORDER BY movie_id, similarity DESC, neighbour_id")) {
                ps.setLong(1, versionId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        neighbours.computeIfAbsent(rs.getInt(1), id -> new ArrayList<>())
                                .add(new Neighbour(rs.getInt(1), rs.getInt(2), rs.getDouble(3), rs.getInt(4)));
                    }
                }
            }
            return Optional.of(new CachedVersion(revision, neighbours));
        });
    }

    @Override
    public OptionalLong activeRevision(String metric, String fingerprint) {
        return database.read("check similarity cache", c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT snapshot_revision FROM similarity_cache_versions "
                            + "WHERE metric = ? AND config_fingerprint = ? AND active = TRUE")) {
                ps.setString(1, metric);
                ps.setString(2, fingerprint);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? OptionalLong.of(rs.getLong(1)) : OptionalLong.empty();
                }
            }
        });
    }

    @Override
    public int changesSinceCache() {
        return database.read("read change counter", c -> {
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT changes_since_cache FROM data_state WHERE id = 1")) {
                rs.next();
                return rs.getInt(1);
            }
        });
    }

    private static long insertVersion(Connection c, String metric, String fingerprint, long revision)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO similarity_cache_versions (metric, config_fingerprint, snapshot_revision, active, created_at) "
                        + "VALUES (?, ?, ?, FALSE, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, metric);
            ps.setString(2, fingerprint);
            ps.setLong(3, revision);
            ps.setObject(4, LocalDateTime.now(ZoneOffset.UTC));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private static void insertRows(Connection c, long versionId, List<Neighbour> rows) throws SQLException {
        for (int start = 0; start < rows.size(); start += CHUNK) {
            List<Neighbour> chunk = rows.subList(start, Math.min(start + CHUNK, rows.size()));
            String sql = "INSERT INTO item_similarities (version_id, movie_id, neighbour_id, similarity, overlap) VALUES "
                    + String.join(", ", Collections.nCopies(chunk.size(), "(?, ?, ?, ?, ?)"));
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                int i = 1;
                for (Neighbour n : chunk) {
                    ps.setLong(i++, versionId);
                    ps.setInt(i++, n.movieId());
                    ps.setInt(i++, n.neighbourId());
                    ps.setDouble(i++, n.similarity());
                    ps.setInt(i++, n.overlap());
                }
                ps.executeUpdate();
            }
        }
    }

    private static void deleteOldVersions(Connection c, String metric, String fingerprint, long keepId)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE s FROM item_similarities s JOIN similarity_cache_versions v ON v.version_id = s.version_id "
                        + "WHERE v.metric = ? AND v.config_fingerprint = ? AND v.version_id <> ?")) {
            ps.setString(1, metric);
            ps.setString(2, fingerprint);
            ps.setLong(3, keepId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE FROM similarity_cache_versions WHERE metric = ? AND config_fingerprint = ? AND version_id <> ?")) {
            ps.setString(1, metric);
            ps.setString(2, fingerprint);
            ps.setLong(3, keepId);
            ps.executeUpdate();
        }
    }
}
