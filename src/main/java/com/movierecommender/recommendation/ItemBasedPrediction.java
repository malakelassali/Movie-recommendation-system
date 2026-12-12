package com.movierecommender.recommendation;

import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

/** A predicted rating and the movie ratings used to calculate it. */
public record ItemBasedPrediction(
        int userId,
        int movieId,
        long snapshotRevision,
        OptionalDouble movieMean,
        OptionalDouble predictedRating,
        OptionalDouble unclampedRating,
        List<Contribution> contributions,
        FallbackReason fallbackReason) {

    public ItemBasedPrediction {
        if (userId <= 0 || movieId <= 0 || snapshotRevision < 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive and revision nonnegative");
        }
        Objects.requireNonNull(movieMean, "Movie mean must not be null");
        Objects.requireNonNull(predictedRating, "Prediction must not be null");
        Objects.requireNonNull(unclampedRating, "Unclamped prediction must not be null");
        contributions= List.copyOf(contributions);
        Objects.requireNonNull(fallbackReason, "Fallback reason must not be null");
    }

    public record Contribution(int movieId, int overlap, double similarity,
                               double rating, double movieMean) {
        public double weightedDeviation() {
            return similarity * (rating - movieMean);
        }
    }

    public enum FallbackReason {
        NONE,
        NO_TRAINING_RATINGS,
        UNKNOWN_USER,
        UNKNOWN_MOVIE,
        NO_ELIGIBLE_NEIGHBOURS,
        NO_RATING_SUPPORT
    }
}
