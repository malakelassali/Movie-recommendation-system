package com.movierecommender.dao;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Properties;

/** Connection settings read from db.properties (git-ignored; see db.properties.example). */
public record DbConfig(String url, String user, String password) {

    public static final String DEFAULT_FILE = "db.properties";
    /** Optional system property that points to a different settings file. */
    public static final String PATH_PROPERTY = "movierec.db.config";

    public DbConfig {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("db.url is missing");
        }
        if (user == null || user.isBlank()) {
            throw new IllegalArgumentException("db.user is missing");
        }
        password = password == null ? "" : password;
    }

    public static DbConfig fromProperties(Properties properties) {
        return new DbConfig(
                trim(properties.getProperty("db.url")),
                trim(properties.getProperty("db.user")),
                properties.getProperty("db.password"));
    }

    public static DbConfig load(Path file) {
        Properties properties = new Properties();
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(in);
        } catch (NoSuchFileException e) {
            throw new RepositoryException("Database settings file not found: " + file.toAbsolutePath()
                    + ". Copy db.properties.example to db.properties and set your password.", e);
        } catch (IOException e) {
            throw new RepositoryException("Could not read database settings from " + file.toAbsolutePath(), e);
        }
        try {
            return fromProperties(properties);
        } catch (IllegalArgumentException e) {
            throw new RepositoryException("Invalid database settings in " + file.toAbsolutePath()
                    + ": " + e.getMessage(), e);
        }
    }

    /** Reads ./db.properties, or the file named by -Dmovierec.db.config. */
    public static DbConfig loadDefault() {
        String override = System.getProperty(PATH_PROPERTY);
        return load(Path.of(override == null || override.isBlank() ? DEFAULT_FILE : override));
    }

    /** Never prints the password. */
    @Override
    public String toString() {
        return "DbConfig[url=" + url + ", user=" + user + ", password=****]";
    }

    private static String trim(String value) {
        return value == null ? null : value.strip();
    }
}
