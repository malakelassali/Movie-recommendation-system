package com.movierecommender.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Hands out one short-lived connection per operation. Connections are always closed, and every
 * SQLException leaves this class as a RepositoryException with an actionable message.
 */
public final class Database {

    @FunctionalInterface
    public interface ConnectionSource {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final ConnectionSource source;

    public Database(DbConfig config) {
        this(() -> DriverManager.getConnection(config.url(), config.user(), config.password()));
    }

    /** Lets tests supply (and observe) their own connections. */
    public Database(ConnectionSource source) {
        this.source = source;
    }

    /** Runs read-only work on its own connection. */
    public <T> T read(String action, SqlWork<T> work) {
        try (Connection connection = source.open()) {
            return work.run(connection);
        } catch (SQLException e) {
            throw translate(action, e);
        }
    }

    /**
     * Runs work in one transaction: commit on success, rollback on any failure.
     * RuntimeExceptions thrown by the work (e.g. validation) propagate unchanged after rollback.
     */
    public <T> T inTransaction(String action, SqlWork<T> work) {
        try (Connection connection = source.open()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw translate(action, e);
        }
    }

    static RepositoryException translate(String action, SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        String hint;
        if (state.startsWith("08")) {
            hint = "cannot connect to the database. Check that MySQL is running (docker compose up -d) "
                    + "and that db.url in db.properties is correct";
        } else if (state.equals("28000")) {
            hint = "the database rejected the user name or password. Check db.user and db.password in db.properties";
        } else if (state.startsWith("23")) {
            hint = "the database rejected the data (" + e.getMessage() + ")";
        } else if (state.equals("42S02") || state.equals("42S22")) {
            hint = "the database schema is missing or out of date. Run the Flyway migrations (DatabaseMigrator)";
        } else {
            hint = e.getMessage();
        }
        return new RepositoryException("Could not " + action + ": " + hint, e);
    }
}
