package com.movierecommender.data;

import com.movierecommender.dao.Database;
import com.movierecommender.data.MovieLensParsers.GenreRow;
import com.movierecommender.data.MovieLensParsers.MovieRow;
import com.movierecommender.data.MovieLensParsers.RatingRow;
import com.movierecommender.data.MovieLensParsers.UserRow;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Imports an unmodified MovieLens 100K folder into an empty, migrated database.
 *
 * <ol>
 *   <li>The SHA-256 checksum of the four files is looked up in import_log; a known checksum is a no-op.</li>
 *   <li>All four files are parsed and cross-checked in memory first, so bad input never reaches the database.</li>
 *   <li>Everything is written in ONE transaction together with the import_log row: all or nothing.</li>
 * </ol>
 */
public final class MovieLensImporter {

    private static final List<String> FILES = List.of(
            MovieLensParsers.GENRE_FILE, MovieLensParsers.USER_FILE,
            MovieLensParsers.ITEM_FILE, MovieLensParsers.DATA_FILE);

    /** Rows per INSERT statement: few round trips, well below MySQL's 65535 placeholder limit. */
    private static final int CHUNK_SIZE = 1000;

    private final Database database;
    private final Clock clock;

    public MovieLensImporter(Database database) {
        this(database, Clock.systemUTC());
    }

    public MovieLensImporter(Database database, Clock clock) {
        this.database = Objects.requireNonNull(database);
        this.clock = Objects.requireNonNull(clock).withZone(ZoneOffset.UTC);
    }

    public ImportSummary importFrom(Path directory) {
        long started = System.nanoTime();
        requireFiles(directory);
        String checksum = checksum(directory);

        if (isAlreadyImported(checksum)) {
            return currentState(checksum, started);
        }

        List<GenreRow> genres = MovieLensParsers.parseGenres(directory.resolve(MovieLensParsers.GENRE_FILE));
        List<UserRow> users = MovieLensParsers.parseUsers(directory.resolve(MovieLensParsers.USER_FILE));
        List<MovieRow> movies = MovieLensParsers.parseMovies(directory.resolve(MovieLensParsers.ITEM_FILE), genres);
        Set<Integer> userIds = users.stream().map(UserRow::id).collect(Collectors.toSet());
        Set<Integer> movieIds = movies.stream().map(MovieRow::id).collect(Collectors.toSet());
        List<RatingRow> ratings = MovieLensParsers.parseRatings(
                directory.resolve(MovieLensParsers.DATA_FILE), userIds, movieIds);

        List<int[]> movieGenreLinks = new ArrayList<>();
        for (MovieRow movie : movies) {
            for (int genreId : movie.genreIds()) {
                movieGenreLinks.add(new int[]{movie.id(), genreId});
            }
        }
        LocalDateTime importedAt = LocalDateTime.now(clock);

        database.inTransaction("import MovieLens data", connection -> {
            requireEmptyDatabase(connection);
            insertInChunks(connection, "genres", "genre_id, name", 2, genres, (ps, i, g) -> {
                ps.setInt(i, g.id());
                ps.setString(i + 1, g.name());
                return i + 2;
            });
            insertInChunks(connection, "users", "user_id, display_name", 2, users, (ps, i, u) -> {
                ps.setInt(i, u.id());
                ps.setString(i + 1, "User " + u.id()); // the dataset has no names
                return i + 2;
            });
            insertInChunks(connection, "movies", "movie_id, title, release_year", 3, movies, (ps, i, m) -> {
                ps.setInt(i, m.id());
                ps.setString(i + 1, m.title());
                if (m.releaseYear().isPresent()) {
                    ps.setInt(i + 2, m.releaseYear().getAsInt());
                } else {
                    ps.setNull(i + 2, Types.SMALLINT);
                }
                return i + 3;
            });
            insertInChunks(connection, "movie_genres", "movie_id, genre_id", 2, movieGenreLinks, (ps, i, link) -> {
                ps.setInt(i, link[0]);
                ps.setInt(i + 1, link[1]);
                return i + 2;
            });
            insertInChunks(connection, "ratings", "user_id, movie_id, rating, rated_at", 4, ratings, (ps, i, r) -> {
                ps.setInt(i, r.userId());
                ps.setInt(i + 1, r.movieId());
                ps.setInt(i + 2, r.stars());
                ps.setObject(i + 3, r.ratedAt());
                return i + 4;
            });
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO import_log (checksum, imported_at) VALUES (?, ?)")) {
                statement.setString(1, checksum);
                statement.setObject(2, importedAt);
                statement.executeUpdate();
            }
            return null;
        });

        return new ImportSummary(checksum, false, genres.size(), users.size(), movies.size(),
                movieGenreLinks.size(), ratings.size(), elapsedSince(started));
    }

    /**
     * SHA-256 over the four files in a fixed order. For each file the name, the length and the raw bytes
     * go into the digest, so renamed, truncated or edited files give a different checksum.
     */
    public static String checksum(Path directory) {
        requireFiles(directory);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (String name : FILES) {
                Path file = directory.resolve(name);
                digest.update(name.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(ByteBuffer.allocate(Long.BYTES).putLong(Files.size(file)).array());
                try (InputStream in = Files.newInputStream(file)) {
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        digest.update(buffer, 0, read);
                    }
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        } catch (IOException e) {
            throw new ImportException("Could not read the MovieLens files in " + directory.toAbsolutePath()
                    + ": " + e.getMessage());
        }
    }

    private static void requireFiles(Path directory) {
        if (!Files.isDirectory(directory)) {
            throw new ImportException("MovieLens folder not found: " + directory.toAbsolutePath());
        }
        for (String name : FILES) {
            if (!Files.isRegularFile(directory.resolve(name))) {
                throw new ImportException("Missing " + name + " in " + directory.toAbsolutePath()
                        + " (expected the unpacked ml-100k folder)");
            }
        }
    }

    private boolean isAlreadyImported(String checksum) {
        return database.read("check import history", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM import_log WHERE checksum = ?")) {
                statement.setString(1, checksum);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next();
                }
            }
        });
    }

    private ImportSummary currentState(String checksum, long started) {
        return database.read("count imported data", connection -> new ImportSummary(
                checksum, true,
                count(connection, "genres"), count(connection, "users"), count(connection, "movies"),
                count(connection, "movie_genres"), count(connection, "ratings"), elapsedSince(started)));
    }

    private static int count(Connection connection, String table) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            return rows.getInt(1);
        }
    }

    /** A different dataset (or the tiny seed) would collide with the new IDs, so refuse before writing. */
    private static void requireEmptyDatabase(Connection connection) throws SQLException {
        long existing = (long) count(connection, "genres") + count(connection, "users")
                + count(connection, "movies") + count(connection, "ratings");
        if (existing > 0) {
            throw new ImportException("The database already contains users, movies, genres or ratings that did not "
                    + "come from this import. Reset the database first (docker compose down -v, docker compose up -d), "
                    + "then run the import again.");
        }
    }

    @FunctionalInterface
    private interface RowBinder<T> {
        /** Binds one row starting at parameter index and returns the next free index. */
        int bind(PreparedStatement statement, int index, T row) throws SQLException;
    }

    private static <T> void insertInChunks(Connection connection, String table, String columns, int columnCount,
                                           List<T> rows, RowBinder<T> binder) throws SQLException {
        String rowPlaceholders = "(" + String.join(", ", Collections.nCopies(columnCount, "?")) + ")";
        for (int start = 0; start < rows.size(); start += CHUNK_SIZE) {
            List<T> chunk = rows.subList(start, Math.min(start + CHUNK_SIZE, rows.size()));
            String sql = "INSERT INTO " + table + " (" + columns + ") VALUES "
                    + String.join(", ", Collections.nCopies(chunk.size(), rowPlaceholders));
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                int index = 1;
                for (T row : chunk) {
                    index = binder.bind(statement, index, row);
                }
                statement.executeUpdate();
            }
        }
    }

    private static Duration elapsedSince(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos);
    }
}
