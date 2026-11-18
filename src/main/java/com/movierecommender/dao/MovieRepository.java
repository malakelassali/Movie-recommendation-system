package com.movierecommender.dao;

import com.movierecommender.domain.Movie;

import java.util.List;
import java.util.Optional;

/** Read access to the movie catalogue, independent of JDBC and JavaFX. */
public interface MovieRepository {
    /**
     * Returns up to limit movies after skipping offset matching movies.
     * The title query is a case-insensitive substring. The genre filter is a
     * case-insensitive exact match on a genre name. Strip surrounding whitespace
     * from both inputs. Use an empty string to omit either filter.
     * Order results by case-insensitive title, then by ascending movie ID.
     * Both strings must be non-null, offset must be nonnegative, and limit
     * must be positive. Return an empty list when no movies match the page.
     */
    List<Movie> search(String titleQuery, String genre, int offset, int limit);

    /**
     * Looks up a movie and its genres by positive ID.
     * Returns empty when the movie is absent.
     */
    Optional<Movie> findById(int movieId);
}

