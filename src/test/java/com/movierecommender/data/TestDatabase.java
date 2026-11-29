package com.movierecommender.data;

import org.testcontainers.containers.MySQLContainer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * Gives each test its own empty, throw-away schema on a real MySQL server.
 *
 * Server selection:
 *  - If -Dtest.jdbc.url is set, that server is used. Give a SERVER-level URL with no
 *    database name and no parameters, e.g. jdbc:mysql://localhost:3306/ , plus
 *    -Dtest.jdbc.user and -Dtest.jdbc.password. The user needs CREATE/DROP privileges.
 *  - Otherwise a pinned MySQL image is started once per JVM with Testcontainers.
 *
 * Only schemas named movierec_test_* are ever created or dropped, so application data is untouched.
 */
public final class TestDatabase implements AutoCloseable {

    private static final String PARAMS = "?allowPublicKeyRetrieval=true&useSSL=false";
    private static final String MYSQL_IMAGE = "mysql:8.0.36";

    private static MySQLContainer<?> container;
    private static String serverUrl;
    private static String serverUser;
    private static String serverPassword;

    private final String schema = "movierec_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private static synchronized void ensureServer() {
        if (serverUrl != null) {
            return;
        }
        String supplied = System.getProperty("test.jdbc.url");
        if (supplied != null && !supplied.isBlank()) {
            serverUrl = supplied.endsWith("/") ? supplied : supplied + "/";
            serverUser = System.getProperty("test.jdbc.user", "root");
            serverPassword = System.getProperty("test.jdbc.password", "");
        } else {
            container = new MySQLContainer<>(MYSQL_IMAGE).withUsername("root").withPassword("test");
            container.start();
            serverUrl = "jdbc:mysql://" + container.getHost() + ":" + container.getMappedPort(3306) + "/";
            serverUser = "root";
            serverPassword = "test";
        }
    }

    public static TestDatabase createEmpty() throws SQLException {
        ensureServer();
        TestDatabase db = new TestDatabase();
        try (Connection c = DriverManager.getConnection(serverUrl + PARAMS, serverUser, serverPassword);
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE `" + db.schema + "` CHARACTER SET utf8mb4");
        }
        return db;
    }

    public String url() {
        return serverUrl + schema + PARAMS;
    }

    public String user() {
        return serverUser;
    }

    public String password() {
        return serverPassword;
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url(), serverUser, serverPassword);
    }

    public DatabaseMigrator migrator() {
        return new DatabaseMigrator(url(), serverUser, serverPassword);
    }

    /** Loads src/test/resources/seed/tiny_seed.sql into this schema (migrate first). */
    public void loadSeed() throws SQLException {
        String sql;
        try (InputStream in = TestDatabase.class.getResourceAsStream("/seed/tiny_seed.sql")) {
            if (in == null) {
                throw new IllegalStateException("seed/tiny_seed.sql not found on test classpath");
            }
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (Connection c = connect(); Statement s = c.createStatement()) {
            for (String stmt : sql.replaceAll("(?m)^--.*$", "").split(";")) {
                if (!stmt.isBlank()) {
                    s.execute(stmt);
                }
            }
        }
    }

    @Override
    public void close() throws SQLException {
        try (Connection c = DriverManager.getConnection(serverUrl + PARAMS, serverUser, serverPassword);
             Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS `" + schema + "`");
        }
    }
}
