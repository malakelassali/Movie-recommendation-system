package com.movierecommender.dao;

import com.movierecommender.domain.Movie;


import java.util.Optional;
import java.util.Set;

// Repository: keep movie storage out of the screens.
public interface MovieRepository {
    /**
     * Title match is a case-insensitive "contains"; blank or null means no title filter.
     * A movie matches the genre filter when it has at least one of the given genres;
     * an empty set means no genre filter. Pages are zero-based, ordered by title then id.
     */
    Page<Movie> search(String titleQuery, Set<Integer> genreIds, int page, int size);

    Optional<Movie> findById(int movieId);
}
