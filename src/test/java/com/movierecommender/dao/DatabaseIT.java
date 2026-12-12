package com.movierecommender.dao;

import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Resources close after success and failure; transactions commit or roll back as a unit. */
class DatabaseIT extends RepositoryTestBase {

    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicInteger closed = new AtomicInteger();

    /** A Database whose connections report when they are opened and closed. */
    private Database tracked() {
        return new Database(() -> {
            Connection real = DriverManager.getConnection(testDb.url(), testDb.user(), testDb.password());
            opened.incrementAndGet();
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if (method.getName().equals("close")) {
                            closed.incrementAndGet();
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        });
    }

    private void assertAllConnectionsClosed() {
        assertEquals(opened.get(), closed.get());
        assertTrue(opened.get() > 0);
    }

    @Test
    void connectionClosesAfterSuccessfulRead() {
        int result = tracked().read("test", connection -> 1);

        assertEquals(1, result);
        assertAllConnectionsClosed();
    }

    @Test
    void connectionClosesAfterFailedRead() {
        RepositoryException e = assertThrows(RepositoryException.class, () -> tracked().read("run a bad query", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeQuery("SELECT * FROM no_such_table");
            }
            return 0;
        }));

        assertTrue(e.getMessage().startsWith("Could not run a bad query"));
        assertTrue(e.getMessage().contains("schema"));
        assertAllConnectionsClosed();
    }

    @Test
    void transactionCommitsOnSuccess() throws SQLException {
        tracked().inTransaction("add user", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO users (display_name) VALUES ('Committed')");
            }
            return null;
        });

        assertEquals(6, scalar("SELECT COUNT(*) FROM users"));
        assertAllConnectionsClosed();
    }

    @Test
    void transactionRollsBackEverythingOnSqlFailure() throws SQLException {
        assertThrows(RepositoryException.class, () -> tracked().inTransaction("add user and bad rating", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO users (display_name) VALUES ('Rolled back')");
                statement.executeUpdate("INSERT INTO ratings VALUES (999, 1, 3, NOW())"); // unknown user
            }
            return null;
        }));

        assertEquals(5, scalar("SELECT COUNT(*) FROM users"));
        assertAllConnectionsClosed();
    }

    @Test
    void runtimeExceptionRollsBackAndPropagatesUnchanged() throws SQLException {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> tracked().inTransaction("fail", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO users (display_name) VALUES ('Rolled back')");
            }
            throw new IllegalStateException("boom");
        }));

        assertEquals("boom", e.getMessage());
        assertEquals(5, scalar("SELECT COUNT(*) FROM users"));
        assertAllConnectionsClosed();
    }

    @Test
    void unreachableServerGivesAnActionableMessage() {
        Database unreachable = new Database(new DbConfig("jdbc:mysql://localhost:1/none?connectTimeout=2000", "x", "y"));

        RepositoryException e = assertThrows(RepositoryException.class, () -> unreachable.read("load movie 1", connection -> 1));

        assertTrue(e.getMessage().contains("cannot connect"), e.getMessage());
        assertTrue(e.getMessage().contains("docker compose up"), e.getMessage());
    }
}
