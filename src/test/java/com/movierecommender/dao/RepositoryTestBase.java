package com.movierecommender.dao;

import com.movierecommender.data.TestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Fresh migrated + seeded MySQL schema for every test (seed: 5 users, 6 movies, 15 ratings). */
abstract class RepositoryTestBase {

    protected TestDatabase testDb;
    protected Database database;

    @BeforeEach
    void openDatabase() throws SQLException {
        testDb = TestDatabase.createEmpty();
        testDb.migrator().migrate();
        testDb.loadSeed();
        database = new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password()));
    }

    @AfterEach
    void dropDatabase() throws SQLException {
        if (testDb != null) {
            testDb.close();
        }
    }

    /** Direct SQL on a separate connection, to check what is really stored. */
    protected int scalar(String sql) throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    protected String text(String sql) throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    protected void exec(String sql) throws SQLException {
        try (Connection c = testDb.connect(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }
}
