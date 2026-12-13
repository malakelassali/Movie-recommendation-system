package com.movierecommender.dao;

import com.movierecommender.domain.Movie;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;

public final class JdbcMovieStatisticsRepository implements MovieStatisticsRepository {

    private static final int CHUNK_SIZE = 1000;

    private final Database database;

    public JdbcMovieStatisticsRepository(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Revisioned<Map<Integer, MovieStats>> statsFor(Collection<Integer> movieIds) {
        List<Integer> ids = List.copyOf(Objects.requireNonNull(movieIds));
        return database.inSnapshot("load rating statistics", connection -> {
            long revision = readRevision(connection);
            Map<Integer, MovieStats> stats = new HashMap<>();
            for (int start = 0; start < ids.size(); start += CHUNK_SIZE) {
                List<Integer> chunk = ids.subList(start, Math.min(start + CHUNK_SIZE, ids.size()));
                String sql = "SELECT movie_id, COUNT(*), AVG(rating) FROM ratings WHERE movie_id IN ("
                        + String.join(", ", Collections.nCopies(chunk.size(), "?")) + ") GROUP BY movie_id";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    int index = 1;
                    for (Integer id : chunk) {
                        statement.setInt(index++, id);
                    }
                    try (ResultSet rows = statement.executeQuery()) {
                        while (rows.next()) {
                            stats.put(rows.getInt(1), new MovieStats(rows.getInt(1), rows.getInt(2), rows.getDouble(3)));
                        }
                    }
                }
            }
            return new Revisioned<>(revision, Map.copyOf(stats));
        });
    }

    @Override
    public Revisioned<List<PopularMovie>> popularCandidates(int userId, int limit) {
        requirePositive(limit, "limit");
        return database.inSnapshot("load popular movies", connection -> {
            long revision = readRevision(connection);
            List<MovieStats> ranked = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT r.movie_id, COUNT(*) AS rating_count, AVG(r.rating) AS average_rating "
                            + "FROM ratings r "
                            + "WHERE NOT EXISTS (SELECT 1 FROM ratings own WHERE own.user_id = ? AND own.movie_id = r.movie_id) "
                            + "GROUP BY r.movie_id "
                            + "ORDER BY rating_count DESC, average_rating DESC, r.movie_id "
                            + "LIMIT ?")) {
                statement.setInt(1, userId);
                statement.setInt(2, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        ranked.add(new MovieStats(rows.getInt(1), rows.getInt(2), rows.getDouble(3)));
                    }
                }
            }
            return new Revisioned<>(revision, withMovies(connection, ranked));
        });
    }

    private static List<PopularMovie> withMovies(Connection connection, List<MovieStats> ranked) throws SQLException {
        if (ranked.isEmpty()) {
            return List.of();
        }
        List<Integer> ids = ranked.stream().map(MovieStats::movieId).toList();
        Map<Integer, List<String>> genres = JdbcMovieRepository.loadGenres(connection, ids);
        Map<Integer, Object[]> details = new HashMap<>();
        String sql = "SELECT movie_id, title, release_year FROM movies WHERE movie_id IN ("
                + String.join(", ", Collections.nCopies(ids.size(), "?")) + ")";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (Integer id : ids) {
                statement.setInt(index++, id);
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    int year = rows.getInt("release_year");
                    details.put(rows.getInt("movie_id"), new Object[]{
                            rows.getString("title"), rows.wasNull() ? OptionalInt.empty() : OptionalInt.of(year)});
                }
            }
        }
        List<PopularMovie> result = new ArrayList<>();
        for (MovieStats stats : ranked) {
            Object[] detail = details.get(stats.movieId());
            Movie movie = new Movie(stats.movieId(), (String) detail[0], (OptionalInt) detail[1],
                    genres.getOrDefault(stats.movieId(), List.of()));
            result.add(new PopularMovie(movie, stats.ratingCount(), stats.averageRating()));
        }
        return result;
    }

    @Override
    public Revisioned<List<CoRatedPair>> coRatedWith(int movieId, int minOverlap, int limit) {
        requirePositive(minOverlap, "minOverlap");
        requirePositive(limit, "limit");
        return database.inSnapshot("load co-rated movies", connection -> {
            long revision = readRevision(connection);
            List<CoRatedPair> pairs = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT r2.movie_id, COUNT(*) AS overlap "
                            + "FROM ratings r1 JOIN ratings r2 ON r2.user_id = r1.user_id AND r2.movie_id <> r1.movie_id "
                            + "WHERE r1.movie_id = ? "
                            + "GROUP BY r2.movie_id HAVING overlap >= ? "
                            + "ORDER BY overlap DESC, r2.movie_id "
                            + "LIMIT ?")) {
                statement.setInt(1, movieId);
                statement.setInt(2, minOverlap);
                statement.setInt(3, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        pairs.add(new CoRatedPair(movieId, rows.getInt(1), rows.getInt(2)));
                    }
                }
            }
            return new Revisioned<>(revision, List.copyOf(pairs));
        });
    }

    @Override
    public Revisioned<List<CoRatedPair>> coRatedPairs(int minOverlap, int limit) {
        requirePositive(minOverlap, "minOverlap");
        requirePositive(limit, "limit");
        return database.inSnapshot("load co-rated pairs", connection -> {
            long revision = readRevision(connection);
            List<CoRatedPair> pairs = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT r1.movie_id AS first_movie, r2.movie_id AS second_movie, COUNT(*) AS overlap "
                            + "FROM ratings r1 JOIN ratings r2 ON r2.user_id = r1.user_id AND r2.movie_id > r1.movie_id "
                            + "GROUP BY r1.movie_id, r2.movie_id HAVING overlap >= ? "
                            + "ORDER BY overlap DESC, first_movie, second_movie "
                            + "LIMIT ?")) {
                statement.setInt(1, minOverlap);
                statement.setInt(2, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        pairs.add(new CoRatedPair(rows.getInt(1), rows.getInt(2), rows.getInt(3)));
                    }
                }
            }
            return new Revisioned<>(revision, List.copyOf(pairs));
        });
    }

    private static long readRevision(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT ratings_revision FROM data_state WHERE id = 1");
             ResultSet rows = statement.executeQuery()) {
            if (!rows.next()) {
                throw new SQLException("data_state row is missing; run the Flyway migrations");
            }
            return rows.getLong(1);
        }
    }

    private static void requirePositive(int value, String name) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be at least 1");
        }
    }
}
