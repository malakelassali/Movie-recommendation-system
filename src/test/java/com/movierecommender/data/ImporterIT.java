package com.movierecommender.data;

import com.movierecommender.dao.Database;
import com.movierecommender.dao.DbConfig;
import com.movierecommender.dao.JdbcUserRepository;
import com.movierecommender.dao.RepositoryException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Import tests against real MySQL. Most use a tiny dataset written into a temp folder; the last one imports
 * the real ml-100k folder if it is present (default data/movielens/ml-100k, or -Dmovielens.dir=...).
 */
class ImporterIT {

    @TempDir
    Path dir;

    private TestDatabase testDb;
    private Database database;

    @BeforeEach
    void setUp() throws SQLException, IOException {
        testDb = TestDatabase.createEmpty();
        testDb.migrator().migrate(); // schema only: no seed, the importer needs an empty database
        database = new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password()));
        writeTinyDataset(dir);
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (testDb != null) {
            testDb.close();
        }
    }

    /* 3 users (ids 1, 2, 7), 3 movies, 4 genres, 5 ratings. Movie 2 has an accented title, movie 3 no date. */
    private static void writeTinyDataset(Path d) throws IOException {
        write(d, "u.genre", "unknown|0\nAction|1\nComedy|2\nDrama|3\n");
        write(d, "u.user", "1|24|M|technician|85711\n2|53|F|other|94043\n7|23|M|student|T8H1N\n");
        write(d, "u.item",
                "1|Toy Story (1995)|01-Jan-1995||http://us.imdb.com/M/title-exact?Toy%20Story%20(1995)|0|0|1|0\n"
                        + "2|Mis\u00e9rables, Les (1995)|01-Jan-1995||http://x|0|0|0|1\n"
                        + "3|unknown||||1|0|0|0\n");
        write(d, "u.data", "1\t1\t5\t881250949\n1\t2\t3\t881250950\n2\t1\t4\t881250951\n"
                + "2\t3\t1\t881250952\n7\t2\t5\t881250953\n");
    }

    private static void write(Path d, String name, String content) throws IOException {
        Files.writeString(d.resolve(name), content, StandardCharsets.ISO_8859_1);
    }

    private int scalar(String sql) throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private String text(String sql) throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private void assertNothingImported() throws SQLException {
        for (String table : new String[]{"genres", "users", "movies", "movie_genres", "ratings", "import_log"}) {
            assertEquals(0, scalar("SELECT COUNT(*) FROM " + table), table + " should be empty");
        }
    }

    @Test
    void freshImportLoadsEverything() throws SQLException {
        ImportSummary summary = new MovieLensImporter(database).importFrom(dir);

        assertFalse(summary.alreadyImported());
        assertEquals(4, summary.genres());
        assertEquals(3, summary.users());
        assertEquals(3, summary.movies());
        assertEquals(3, summary.movieGenreLinks());
        assertEquals(5, summary.ratings());
        assertEquals(4, scalar("SELECT COUNT(*) FROM genres"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM users"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM movies"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM movie_genres"));
        assertEquals(5, scalar("SELECT COUNT(*) FROM ratings"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM import_log"));
        assertEquals(summary.checksum(), text("SELECT checksum FROM import_log"));
    }

    @Test
    void importedValuesAreMappedCorrectly() throws SQLException {
        new MovieLensImporter(database).importFrom(dir);

        assertEquals("User 7", text("SELECT display_name FROM users WHERE user_id = 7"));
        assertEquals("Mis\u00e9rables, Les (1995)", text("SELECT title FROM movies WHERE movie_id = 2"));
        assertEquals("1995", text("SELECT release_year FROM movies WHERE movie_id = 2"));
        assertEquals(null, text("SELECT release_year FROM movies WHERE movie_id = 3"));
        assertEquals("Comedy", text("SELECT g.name FROM movie_genres mg JOIN genres g ON g.genre_id = mg.genre_id "
                + "WHERE mg.movie_id = 1"));
        assertEquals("unknown", text("SELECT g.name FROM movie_genres mg JOIN genres g ON g.genre_id = mg.genre_id "
                + "WHERE mg.movie_id = 3"));
        assertEquals("5", text("SELECT rating FROM ratings WHERE user_id = 1 AND movie_id = 1"));
        assertEquals("1997-12-04 15:55:49", text("SELECT DATE_FORMAT(rated_at, '%Y-%m-%d %H:%i:%s') "
                + "FROM ratings WHERE user_id = 1 AND movie_id = 1"));
    }

    @Test
    void repeatImportIsANoOpWithoutDuplicates() throws SQLException {
        MovieLensImporter importer = new MovieLensImporter(database);
        ImportSummary first = importer.importFrom(dir);

        ImportSummary second = importer.importFrom(dir);

        assertTrue(second.alreadyImported());
        assertEquals(first.checksum(), second.checksum());
        assertEquals(5, second.ratings());
        assertEquals(3, scalar("SELECT COUNT(*) FROM users"));
        assertEquals(5, scalar("SELECT COUNT(*) FROM ratings"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM import_log"));
    }

    @Test
    void newUserAfterImportGetsAnIdAboveEveryImportedOne() {
        new MovieLensImporter(database).importFrom(dir);

        assertEquals(8, new JdbcUserRepository(database).create("Alice").id()); // imported ids: 1, 2, 7
    }

    @Test
    void invalidInputLeavesNothingBehindAndNamesFileAndLine() throws SQLException, IOException {
        write(dir, "u.data", "1\t1\t5\t881250949\n1\t2\t3\t881250950\n2\t1\t6\t881250951\n");

        ImportException e = assertThrows(ImportException.class, () -> new MovieLensImporter(database).importFrom(dir));

        assertEquals("u.data", e.file());
        assertEquals(3, e.line());
        assertNothingImported();
    }

    @Test
    void failureHalfWayThroughTheWritesRollsBackEverything() throws SQLException {
        Database failing = new Database(() -> {
            Connection real = DriverManager.getConnection(testDb.url(), testDb.user(), testDb.password());
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if (method.getName().equals("prepareStatement")
                                && args[0] instanceof String sql && sql.startsWith("INSERT INTO ratings")) {
                            throw new SQLException("simulated failure while inserting ratings");
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException ex) {
                            throw ex.getCause();
                        }
                    });
        });

        assertThrows(RepositoryException.class, () -> new MovieLensImporter(failing).importFrom(dir));

        assertNothingImported(); // genres, users, movies and links had already been written, then rolled back
        assertEquals(5, new MovieLensImporter(database).importFrom(dir).ratings()); // a clean retry works
    }

    @Test
    void refusesToImportOverOtherData() throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO users (user_id, display_name) VALUES (1, 'Someone')");
        }

        ImportException e = assertThrows(ImportException.class, () -> new MovieLensImporter(database).importFrom(dir));

        assertTrue(e.getMessage().contains("already contains"), e.getMessage());
        assertEquals(1, scalar("SELECT COUNT(*) FROM users"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM movies"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM import_log"));
    }

    @Test
    void missingFileIsReportedBeforeAnythingElse() throws IOException, SQLException {
        Files.delete(dir.resolve("u.item"));

        ImportException e = assertThrows(ImportException.class, () -> new MovieLensImporter(database).importFrom(dir));

        assertTrue(e.getMessage().contains("u.item"), e.getMessage());
        assertNothingImported();
    }

    @Test
    void checksumIsStableAndChangesWithContent() throws IOException {
        String first = MovieLensImporter.checksum(dir);

        assertEquals(first, MovieLensImporter.checksum(dir));
        assertEquals(64, first.length());

        write(dir, "u.data", "1\t1\t4\t881250949\n"); // one rating changed
        assertNotEquals(first, MovieLensImporter.checksum(dir));
    }

    @Test
    void realMovieLens100kImportHasTheExpectedCounts() throws SQLException {
        Path real = Path.of(System.getProperty("movielens.dir", "data/movielens/ml-100k"));
        assumeTrue(Files.isDirectory(real), "ml-100k not found at " + real.toAbsolutePath()
                + " (put it there or pass -Dmovielens.dir=...)");
        MovieLensImporter importer = new MovieLensImporter(database);

        ImportSummary summary = importer.importFrom(real);

        assertEquals(19, summary.genres());
        assertEquals(943, summary.users());
        assertEquals(1682, summary.movies());
        assertEquals(100000, summary.ratings());
        assertEquals(943, scalar("SELECT COUNT(*) FROM users"));
        assertEquals(1682, scalar("SELECT COUNT(*) FROM movies"));
        assertEquals(100000, scalar("SELECT COUNT(*) FROM ratings"));
        assertEquals("3", text("SELECT rating FROM ratings WHERE user_id = 196 AND movie_id = 242"));
        assertEquals("1997-12-04 15:55:49", text("SELECT DATE_FORMAT(rated_at, '%Y-%m-%d %H:%i:%s') "
                + "FROM ratings WHERE user_id = 196 AND movie_id = 242"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM movies WHERE movie_id = 267 AND release_year IS NOT NULL"));
        assertEquals(944 - 1, scalar("SELECT MAX(user_id) FROM users"));

        // no garbled accents (UTF-8 decoding of Latin-1 text would produce 'Ã' or the replacement character)
        try (Connection c = testDb.connect(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT title FROM movies")) {
            while (rs.next()) {
                String title = rs.getString(1);
                assertFalse(title.contains("\u00c3") || title.contains("\uFFFD"), "garbled title: " + title);
            }
        }

        ImportSummary again = importer.importFrom(real);
        assertTrue(again.alreadyImported());
        assertEquals(100000, scalar("SELECT COUNT(*) FROM ratings"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM import_log"));
        assertEquals(944, new JdbcUserRepository(database).create("New profile").id());
    }
}
