package com.movierecommender.dao;

import com.movierecommender.domain.Genre;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class JdbcGenreRepository implements GenreRepository {

    private final Database database;

    public JdbcGenreRepository(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public List<Genre> findAll() {
        return database.read("list genres", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT genre_id, name FROM genres ORDER BY name, genre_id");
                 ResultSet rows = statement.executeQuery()) {
                List<Genre> genres = new ArrayList<>();
                while (rows.next()) {
                    genres.add(new Genre(rows.getInt("genre_id"), rows.getString("name")));
                }
                return genres;
            }
        });
    }
}
