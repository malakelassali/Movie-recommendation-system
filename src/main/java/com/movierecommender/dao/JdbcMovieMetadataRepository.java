package com.movierecommender.dao;

import java.net.URI;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

public final class JdbcMovieMetadataRepository implements MovieMetadataRepository {

    private static final int MAX_URL_LENGTH = 512; // movies.poster_url VARCHAR(512)

    private final Database database;

    public JdbcMovieMetadataRepository(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Optional<MovieMetadata> find(int movieId) {
        return database.read("load metadata of movie " + movieId, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT tmdb_id, poster_url FROM movies WHERE movie_id = ?")) {
                statement.setInt(1, movieId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.<MovieMetadata>empty();
                    }
                    int tmdbId = rows.getInt("tmdb_id");
                    OptionalInt provider = rows.wasNull() ? OptionalInt.empty() : OptionalInt.of(tmdbId);
                    return Optional.of(new MovieMetadata(movieId, provider,
                            Optional.ofNullable(rows.getString("poster_url"))));
                }
            }
        });
    }

    @Override
    public void save(int movieId, int tmdbId, String posterUrl) {
        if (tmdbId <= 0) {
            throw new IllegalArgumentException("TMDB ID must be positive");
        }
        String url = validatedUrl(posterUrl);
        database.inTransaction("save metadata of movie " + movieId, connection -> {
            int updated;
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE movies SET tmdb_id = ?, poster_url = ? WHERE movie_id = ?")) {
                statement.setInt(1, tmdbId);
                statement.setString(2, url);
                statement.setInt(3, movieId);
                updated = statement.executeUpdate();
            }
            if (updated == 0 && !movieExists(connection, movieId)) { // 0 can also mean "unchanged"
                throw new RepositoryException("Could not save metadata: movie " + movieId + " does not exist", null);
            }
            return null;
        });
    }

    private static boolean movieExists(java.sql.Connection connection, int movieId) throws java.sql.SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM movies WHERE movie_id = ?")) {
            statement.setInt(1, movieId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    private static String validatedUrl(String posterUrl) {
        if (posterUrl == null) {
            return null;
        }
        String url = posterUrl.strip();
        if (url.isEmpty() || url.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("Poster URL must be 1 to " + MAX_URL_LENGTH + " characters");
        }
        String scheme;
        try {
            scheme = URI.create(url).getScheme();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Poster URL is not a valid URL: " + url, e);
        }
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Poster URL must start with http:// or https://");
        }
        return url;
    }
}
