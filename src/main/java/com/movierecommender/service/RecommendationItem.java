package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.ScoredMovie;
import java.util.Objects;

public record RecommendationItem(Movie movie, ScoredMovie score,
                                 RecommendationExplanation explanation) {
    public RecommendationItem {
        Objects.requireNonNull(movie);
        Objects.requireNonNull(score);
        Objects.requireNonNull(explanation);
        if (movie.id() != score.movieId()) {
            throw new IllegalArgumentException("Movie and score IDs must agree");
        }
        explanation.evidence().ifPresent(evidence -> {
            if (evidence.movieId() != movie.id() || evidence.predictedRating().isEmpty()
                    || Double.compare(evidence.predictedRating().orElseThrow(), score.predictedRating()) != 0) {
                throw new IllegalArgumentException("Scoring evidence must match the displayed movie and rating");
            }
        });
    }
}
