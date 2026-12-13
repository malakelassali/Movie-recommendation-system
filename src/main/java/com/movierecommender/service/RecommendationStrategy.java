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

    default Ranking rank(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        return new Ranking(snapshot.revision(), recommend(snapshot, catalogue, userId, limit));
    }

    record Ranking(long modelRevision, List<RecommendationItem> items) {
        public Ranking {
            items = List.copyOf(items);
        }
    }
}
