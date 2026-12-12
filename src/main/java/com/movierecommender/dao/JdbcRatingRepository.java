package com.movierecommender.dao;

import com.movierecommender.domain.Rating;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;

public final class JdbcRatingRepository implements RatingRepository {

    private final Database database;
    private final Clock clock;

    public JdbcRatingRepository(Database database) {
        this(database, Clock.systemUTC());
    }

    /** rated_at is always stored as UTC, whatever zone the supplied clock has. */
    public JdbcRatingRepository(Database database, Clock clock) {
        this.database = Objects.requireNonNull(database);
        this.clock = Objects.requireNonNull(clock).withZone(ZoneOffset.UTC);
    }

    @Override
    public RatingChange upsert(int userId, int movieId, int stars) {
        new Rating(userId, movieId, stars); // validates IDs and 1..5 before touching the database
        LocalDateTime ratedAt = LocalDateTime.now(clock);

        return database.inTransaction("save rating", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO ratings (user_id, movie_id, rating, rated_at) VALUES (?, ?, ?, ?) AS new_row "
                            + "ON DUPLICATE KEY UPDATE rating = new_row.rating, rated_at = new_row.rated_at")) {
                statement.setInt(1, userId);
                statement.setInt(2, movieId);
                statement.setInt(3, stars);
                statement.setObject(4, ratedAt);
                statement.executeUpdate();
            }
            // Same transaction as the rating row: both commit or neither does.
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE data_state SET ratings_revision = ratings_revision + 1, "
                            + "changes_since_cache = changes_since_cache + 1 WHERE id = 1")) {
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("data_state row is missing; run the Flyway migrations");
                }
            }
            long revision;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT ratings_revision FROM data_state WHERE id = 1");
                 ResultSet rows = statement.executeQuery()) {
                rows.next();
                revision = rows.getLong(1);
            }
            int userRatingCount;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM ratings WHERE user_id = ?")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    rows.next();
                    userRatingCount = rows.getInt(1);
                }
            }
            return new RatingChange(userId, movieId, stars, revision, userRatingCount);
        });
    }

    @Override
    public Optional<Integer> find(int userId, int movieId) {
        return database.read("load rating", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT rating FROM ratings WHERE user_id = ? AND movie_id = ?")) {
                statement.setInt(1, userId);
                statement.setInt(2, movieId);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(rows.getInt(1)) : Optional.<Integer>empty();
                }
            }
        });
    }

    @Override
    public int countForUser(int userId) {
        return database.read("count ratings", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM ratings WHERE user_id = ?")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    rows.next();
                    return rows.getInt(1);
                }
            }
        });
    }
}
