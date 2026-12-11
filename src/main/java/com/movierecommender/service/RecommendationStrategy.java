package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import java.util.List;

/** Recommendation engines return scores with their calculation evidence. */
// Strategy: switch recommendation methods.
public interface RecommendationStrategy {
    String name();
    List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue,
                                       int userId, int limit);
}
