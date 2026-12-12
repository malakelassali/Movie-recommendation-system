package com.movierecommender.dao;

import com.movierecommender.domain.User;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserRepositoryIT extends RepositoryTestBase {

    @Test
    void createdUserCanBeReadBack() {
        JdbcUserRepository users = new JdbcUserRepository(database);

        User created = users.create("  Alice  ");

        assertEquals("Alice", created.displayName());
        assertEquals(created, users.findById(created.id()).orElseThrow());
    }

    @Test
    void newUserNeverTakesAnImportedId() throws SQLException {
        JdbcUserRepository users = new JdbcUserRepository(database);

        User created = users.create("Alice");

        assertEquals(6, created.id()); // seed holds 1..5
        assertEquals("User 1", users.findById(1).orElseThrow().displayName());
        assertEquals(6, scalar("SELECT COUNT(*) FROM users"));
    }

    @Test
    void findAllOrdersByNameThenId() {
        JdbcUserRepository users = new JdbcUserRepository(database);
        users.create("Zed");
        users.create("Aaron");

        List<String> names = users.findAll().stream().map(User::displayName).toList();

        assertEquals(List.of("Aaron", "User 1", "User 2", "User 3", "User 4", "User 5", "Zed"), names);
    }

    @Test
    void unknownUserIsEmpty() {
        assertTrue(new JdbcUserRepository(database).findById(999).isEmpty());
    }

    @Test
    void blankAndTooLongNamesAreRejectedWithoutWriting() throws SQLException {
        JdbcUserRepository users = new JdbcUserRepository(database);

        assertThrows(IllegalArgumentException.class, () -> users.create("   "));
        assertThrows(IllegalArgumentException.class, () -> users.create(null));
        assertThrows(IllegalArgumentException.class, () -> users.create("x".repeat(101)));
        assertEquals(5, scalar("SELECT COUNT(*) FROM users"));
    }
}
