package com.movierecommender.dao;

import com.movierecommender.domain.User;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcUserRepository implements UserRepository {

    private static final int MAX_NAME_LENGTH = 100; // users.display_name VARCHAR(100)

    private final Database database;

    public JdbcUserRepository(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public User create(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Enter a profile name.");
        }
        String name = displayName.strip();
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Profile names can have at most " + MAX_NAME_LENGTH + " characters.");
        }
        return database.inTransaction("create profile", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO users (display_name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, name);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("No generated ID returned for the new profile");
                    }
                    return new User(keys.getInt(1), name);
                }
            }
        });
    }

    @Override
    public List<User> findAll() {
        return database.read("list profiles", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT user_id, display_name FROM users ORDER BY display_name, user_id");
                 ResultSet rows = statement.executeQuery()) {
                List<User> users = new ArrayList<>();
                while (rows.next()) {
                    users.add(new User(rows.getInt("user_id"), rows.getString("display_name")));
                }
                return users;
            }
        });
    }

    @Override
    public Optional<User> findById(int userId) {
        return database.read("load profile " + userId, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT user_id, display_name FROM users WHERE user_id = ?")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next()
                            ? Optional.of(new User(rows.getInt("user_id"), rows.getString("display_name")))
                            : Optional.<User>empty();
                }
            }
        });
    }
}
