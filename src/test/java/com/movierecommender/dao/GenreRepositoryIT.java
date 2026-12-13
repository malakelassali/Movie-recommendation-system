package com.movierecommender.dao;

import com.movierecommender.domain.Genre;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GenreRepositoryIT extends RepositoryTestBase {

    @Test
    void genresAreListedByName() {
        assertEquals(List.of(new Genre(1, "Action"), new Genre(2, "Comedy"), new Genre(3, "Drama")),
                new JdbcGenreRepository(database).findAll());
    }

    @Test
    void genreIdZeroAndNamesOutOfIdOrderAreKept() throws SQLException {
        exec("INSERT INTO genres (genre_id, name) VALUES (0, 'unknown'), (4, 'Animation')");

        List<String> names = new JdbcGenreRepository(database).findAll().stream().map(Genre::name).toList();

        assertEquals(List.of("Action", "Animation", "Comedy", "Drama", "unknown"), names);
    }
}
