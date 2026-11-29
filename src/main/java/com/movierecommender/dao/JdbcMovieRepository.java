package com.movierecommender.dao;

import com.movierecommender.domain.Movie;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

public final class JdbcMovieRepository implements MovieRepository {

    private final Database database;

    public JdbcMovieRepository(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Page<Movie> search(String titleQuery, Set<Integer> genreIds, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page must not be negative");
        }
        if (size < 1) {
            throw new IllegalArgumentException("Page size must be at least 1");
        }
        Filter filter = Filter.of(titleQuery, genreIds);
        return database.read("search movies", connection -> {
            long total = count(connection, filter);
            if (total == 0) {
                return new Page<Movie>(List.of(), page, size, 0);
            }
            List<MovieRow> rows = fetchPage(connection, filter, page, size);
            Map<Integer, List<String>> genres =
                    loadGenres(connection, rows.stream().map(MovieRow::id).toList());
            List<Movie> movies = new ArrayList<>();
            for (MovieRow row : rows) {
                movies.add(row.toMovie(genres));
            }
            return new Page<>(movies, page, size, total);
        });
    }

    @Override
    public Optional<Movie> findById(int movieId) {
        return database.read("load movie " + movieId, connection -> {
            MovieRow row = null;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT movie_id, title, release_year FROM movies WHERE movie_id = ?")) {
                statement.setInt(1, movieId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (rows.next()) {
                        row = MovieRow.from(rows);
                    }
                }
            }
            if (row == null) {
                return Optional.<Movie>empty();
            }
            return Optional.of(row.toMovie(loadGenres(connection, List.of(movieId))));
        });
    }

    private static long count(Connection connection, Filter filter) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM movies m" + filter.where())) {
            filter.bind(statement);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    private static List<MovieRow> fetchPage(Connection connection, Filter filter, int page, int size)
            throws SQLException {
        String sql = "SELECT m.movie_id, m.title, m.release_year FROM movies m" + filter.where()
                + " ORDER BY m.title, m.movie_id LIMIT ? OFFSET ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int next = filter.bind(statement);
            statement.setInt(next, size);
            statement.setLong(next + 1, (long) page * size);
            try (ResultSet rows = statement.executeQuery()) {
                List<MovieRow> result = new ArrayList<>();
                while (rows.next()) {
                    result.add(MovieRow.from(rows));
                }
                return result;
            }
        }
    }

    /** One query for all movies on the page, so genres never cost one query per movie. */
    private static Map<Integer, List<String>> loadGenres(Connection connection, Collection<Integer> movieIds)
            throws SQLException {
        if (movieIds.isEmpty()) {
            return Map.of();
        }
        String sql = "SELECT mg.movie_id, g.name FROM movie_genres mg "
                + "JOIN genres g ON g.genre_id = mg.genre_id "
                + "WHERE mg.movie_id IN (" + placeholders(movieIds.size()) + ") "
                + "ORDER BY mg.movie_id, g.name";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (Integer id : movieIds) {
                statement.setInt(index++, id);
            }
            try (ResultSet rows = statement.executeQuery()) {
                Map<Integer, List<String>> result = new HashMap<>();
                while (rows.next()) {
                    result.computeIfAbsent(rows.getInt(1), key -> new ArrayList<>()).add(rows.getString(2));
                }
                return result;
            }
        }
    }

    private static String placeholders(int count) {
        return String.join(", ", java.util.Collections.nCopies(count, "?"));
    }

    private record MovieRow(int id, String title, OptionalInt releaseYear) {
        static MovieRow from(ResultSet rows) throws SQLException {
            int year = rows.getInt("release_year");
            OptionalInt releaseYear = rows.wasNull() ? OptionalInt.empty() : OptionalInt.of(year);
            return new MovieRow(rows.getInt("movie_id"), rows.getString("title"), releaseYear);
        }

        Movie toMovie(Map<Integer, List<String>> genres) {
            return new Movie(id, title, releaseYear, genres.getOrDefault(id, List.of()));
        }
    }

    /** WHERE clause plus its parameters, shared by the count and the page query. */
    private record Filter(String where, List<Object> params) {

        static Filter of(String titleQuery, Set<Integer> genreIds) {
            List<String> clauses = new ArrayList<>();
            List<Object> params = new ArrayList<>();
            if (titleQuery != null && !titleQuery.isBlank()) {
                clauses.add("LOWER(m.title) LIKE ? ESCAPE '!'");
                params.add("%" + escapeLike(titleQuery.strip().toLowerCase(Locale.ROOT)) + "%");
            }
            if (genreIds != null && !genreIds.isEmpty()) {
                clauses.add("EXISTS (SELECT 1 FROM movie_genres g WHERE g.movie_id = m.movie_id "
                        + "AND g.genre_id IN (" + placeholders(genreIds.size()) + "))");
                params.addAll(genreIds);
            }
            String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
            return new Filter(where, params);
        }

        /** Binds the filter values and returns the next free parameter index. */
        int bind(PreparedStatement statement) throws SQLException {
            int index = 1;
            for (Object value : params) {
                statement.setObject(index++, value);
            }
            return index;
        }

        private static String escapeLike(String text) {
            return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        }
    }
}
