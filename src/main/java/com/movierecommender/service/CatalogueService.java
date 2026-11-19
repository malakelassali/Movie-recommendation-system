package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import java.util.List;

/** Application-facing catalogue contract. Filters follow MovieRepository semantics. */
public interface CatalogueService {
    List<Movie> search(String titleQuery, String genre, int offset, int limit);
    List<String> genres();
}
