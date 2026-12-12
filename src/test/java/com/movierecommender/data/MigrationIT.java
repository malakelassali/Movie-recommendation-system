package com.movierecommender.data;

import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationIT {

    private TestDatabase db;

    @BeforeEach
    void setUp() throws SQLException {
        db = TestDatabase.createEmpty();
    }

    @AfterEach
    void tearDown() throws SQLException {
        db.close();
    }

    @Test
    void emptyDatabaseMigratesAndCreatesAllTables() throws SQLException {
        MigrateResult result = db.migrator().migrate();
        assertTrue(result.success);
        assertEquals(3, result.migrationsExecuted);

        assertEquals(9, scalar("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() "
                + "AND table_name IN ('users','genres','movies','movie_genres','ratings','data_state',"
                + "'import_log','similarity_cache_versions','item_similarities')"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM data_state"));
    }

    @Test
    void secondMigrationRunIsSafeAndChangesNothing() {
        db.migrator().migrate();
        MigrateResult second = db.migrator().migrate();
        assertTrue(second.success);
        assertEquals(0, second.migrationsExecuted);
    }

    @Test
    void ratingOutsideOneToFiveIsRejected() throws SQLException {
        migrateAndSeed();
        assertThrows(SQLException.class, () -> exec("INSERT INTO ratings VALUES (1,6,0,NOW())"));
        assertThrows(SQLException.class, () -> exec("INSERT INTO ratings VALUES (1,6,6,NOW())"));
    }

    @Test
    void invalidReferencesAreRejected() throws SQLException {
        migrateAndSeed();
        assertThrows(SQLException.class, () -> exec("INSERT INTO ratings VALUES (999,1,3,NOW())"));
        assertThrows(SQLException.class, () -> exec("INSERT INTO ratings VALUES (1,999,3,NOW())"));
        assertThrows(SQLException.class, () -> exec("INSERT INTO movie_genres VALUES (1,99)"));
    }

    @Test
    void oneRatingPerUserAndMovieAndSingleDataStateRow() throws SQLException {
        migrateAndSeed();
        assertThrows(SQLException.class, () -> exec("INSERT INTO ratings VALUES (1,1,3,NOW())"));
        assertThrows(SQLException.class, () -> exec("INSERT INTO data_state (id) VALUES (2)"));
    }

    @Test
    void seedLoadsAndNewUserNeverReusesImportedId() throws SQLException {
        migrateAndSeed();
        assertEquals(5, scalar("SELECT COUNT(*) FROM users"));
        assertEquals(6, scalar("SELECT COUNT(*) FROM movies"));
        assertEquals(15, scalar("SELECT COUNT(*) FROM ratings"));

        try (Connection c = db.connect(); Statement s = c.createStatement()) {
            s.executeUpdate("INSERT INTO users (display_name) VALUES ('New user')", Statement.RETURN_GENERATED_KEYS);
            try (ResultSet keys = s.getGeneratedKeys()) {
                keys.next();
                assertEquals(6, keys.getInt(1));
            }
        }
    }

    @Test
    void movieMetadataColumnsExistAndProviderIdMustBePositive() throws SQLException {
        db.migrator().migrate();
        assertEquals(1, scalar("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'movies' AND column_name = 'poster_url'"));

        exec("INSERT INTO movies (movie_id, title) VALUES (1, 'A')");
        assertThrows(SQLException.class, () -> exec("UPDATE movies SET tmdb_id = 0 WHERE movie_id = 1"));
        exec("UPDATE movies SET tmdb_id = 603, poster_url = 'https://image.tmdb.org/t/p/w500/x.jpg' WHERE movie_id = 1");
    }

    private void migrateAndSeed() throws SQLException {
        db.migrator().migrate();
        db.loadSeed();
    }

    private void exec(String sql) throws SQLException {
        try (Connection c = db.connect(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private int scalar(String sql) throws SQLException {
        try (Connection c = db.connect(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
