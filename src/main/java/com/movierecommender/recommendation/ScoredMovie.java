package com.movierecommender.recommendation;

/** A candidate movie and its predicted rating on the 1 to 5 scale. */
public record ScoredMovie(int movieId, double predictedRating) {
    public ScoredMovie {
        if (movieId <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }
        if (!Double.isFinite(predictedRating) || predictedRating < 1 || predictedRating > 5) {
            throw new IllegalArgumentException("Predicted rating must be finite and between 1 and 5");
        }
    }
}
