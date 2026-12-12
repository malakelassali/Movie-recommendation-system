package com.movierecommender.dao;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain unit test: needs no database. */
class DbConfigTest {

    @TempDir
    Path dir;

    @Test
    void loadsSettingsFromFile() throws IOException {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, "db.url=jdbc:mysql://localhost:3306/movierec\ndb.user=movierec\ndb.password=secret pw \n");

        DbConfig config = DbConfig.load(file);

        assertEquals("jdbc:mysql://localhost:3306/movierec", config.url());
        assertEquals("movierec", config.user());
        assertEquals("secret pw ", config.password()); // passwords are not trimmed
    }

    @Test
    void missingFileExplainsHowToCreateIt() {
        RepositoryException e = assertThrows(RepositoryException.class, () -> DbConfig.load(dir.resolve("nope.properties")));

        assertTrue(e.getMessage().contains("db.properties.example"));
    }

    @Test
    void missingUrlOrUserIsReported() throws IOException {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, "db.user=movierec\ndb.password=x\n");

        RepositoryException e = assertThrows(RepositoryException.class, () -> DbConfig.load(file));

        assertTrue(e.getMessage().contains("db.url"));
    }

    @Test
    void toStringNeverShowsThePassword() {
        String text = new DbConfig("jdbc:mysql://h/db", "u", "topsecret").toString();

        assertFalse(text.contains("topsecret"));
    }
}
