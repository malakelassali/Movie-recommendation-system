package com.movierecommender.dao;

import com.movierecommender.domain.Movie;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Seed movies (genres: 1 Action, 2 Comedy, 3 Drama):
 *  1 Alpha Run [Action]   2 Beta Laughs [Comedy]   3 Gamma Story [Drama]
 *  4 Delta Force [Action, Drama]   5 Epsilon Days [Comedy]   6 Zeta Night [Drama]
 */
class MovieRepositoryIT extends RepositoryTestBase {

    private static final List<String> ALL_BY_TITLE =
            List.of("Alpha Run", "Beta Laughs", "Delta Force", "Epsilon Days", "Gamma Story", "Zeta Night");

    private static List<String> titles(Page<Movie> page) {
        return page.items().stream().map(Movie::title).toList();
    }

    @Test
    void findByIdReturnsMovieWithGenres() {
        Movie movie = new JdbcMovieRepository(database).findById(4).orElseThrow();

        assertEquals("Delta Force", movie.title());
        assertEquals(OptionalInt.of(1997), movie.releaseYear());
        assertEquals(List.of("Action", "Drama"), movie.genres());
    }

    @Test
    void unknownMovieIsEmpty() {
        assertTrue(new JdbcMovieRepository(database).findById(999).isEmpty());
    }

    @Test
    void missingReleaseYearIsEmpty() throws SQLException {
        exec("INSERT INTO movies (movie_id, title) VALUES (7, 'No Year')");

        Movie movie = new JdbcMovieRepository(database).findById(7).orElseThrow();

        assertEquals(OptionalInt.empty(), movie.releaseYear());
        assertEquals(List.of(), movie.genres());
    }

    @Test
    void searchWithoutFiltersReturnsEverythingOrderedByTitle() {
        Page<Movie> page = new JdbcMovieRepository(database).search(null, Set.of(), 0, 10);

        assertEquals(ALL_BY_TITLE, titles(page));
        assertEquals(6, page.totalItems());
    }

    @Test
    void titleMatchIsCaseInsensitiveContains() {
        JdbcMovieRepository movies = new JdbcMovieRepository(database);

        assertEquals(List.of("Gamma Story"), titles(movies.search("STORY", Set.of(), 0, 10)));
        assertEquals(List.of("Gamma Story"), titles(movies.search("  amma s ", Set.of(), 0, 10)));
        assertEquals(ALL_BY_TITLE, titles(movies.search("   ", Set.of(), 0, 10)));
    }

    @Test
    void likeWildcardsInTheQueryAreTreatedAsPlainText() {
        JdbcMovieRepository movies = new JdbcMovieRepository(database);

        assertEquals(0, movies.search("%", Set.of(), 0, 10).totalItems());
        assertEquals(0, movies.search("_", Set.of(), 0, 10).totalItems());
    }

    @Test
    void genreFilterMatchesAnyGivenGenreWithoutDuplicates() {
        JdbcMovieRepository movies = new JdbcMovieRepository(database);

        assertEquals(List.of("Alpha Run", "Delta Force"), titles(movies.search(null, Set.of(1), 0, 10)));

        Page<Movie> actionOrDrama = movies.search(null, Set.of(1, 3), 0, 10);
        assertEquals(List.of("Alpha Run", "Delta Force", "Gamma Story", "Zeta Night"), titles(actionOrDrama));
        assertEquals(4, actionOrDrama.totalItems()); // Delta Force counted once
    }

    @Test
    void titleAndGenreFiltersCombine() {
        Page<Movie> page = new JdbcMovieRepository(database).search("force", Set.of(3), 0, 10);

        assertEquals(List.of("Delta Force"), titles(page));
        assertEquals(List.of("Action", "Drama"), page.items().get(0).genres());
    }

    @Test
    void pagingIsStableAndCoversAllMoviesOnce() {
        JdbcMovieRepository movies = new JdbcMovieRepository(database);

        Page<Movie> first = movies.search(null, Set.of(), 0, 4);
        Page<Movie> second = movies.search(null, Set.of(), 1, 4);
        Page<Movie> beyond = movies.search(null, Set.of(), 2, 4);

        List<String> combined = new ArrayList<>(titles(first));
        combined.addAll(titles(second));
        assertEquals(ALL_BY_TITLE, combined);
        assertEquals(6, first.totalItems());
        assertEquals(6, second.totalItems());
        assertEquals(List.of(), beyond.items());
        assertEquals(6, beyond.totalItems());
        assertEquals(1, second.page());
        assertEquals(4, second.size());
    }

    @Test
    void invalidPagingArgumentsAreRejected() {
        JdbcMovieRepository movies = new JdbcMovieRepository(database);

        assertThrows(IllegalArgumentException.class, () -> movies.search(null, Set.of(), -1, 10));
        assertThrows(IllegalArgumentException.class, () -> movies.search(null, Set.of(), 0, 0));
    }
}
