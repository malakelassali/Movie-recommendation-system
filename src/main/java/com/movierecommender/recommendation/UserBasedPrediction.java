package com.movierecommender.recommendation;

import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

/** A predicted movie rating and the numbers used to calculate it. */
public record UserBasedPrediction(
        int userId,
        int movieId,
        long snapshotRevision,
        OptionalDouble userMean,
        OptionalDouble predictedRating,
        OptionalDouble unclampedRating,
        List<Contribution> contributions,
        FallbackReason fallbackReason) {

    public UserBasedPrediction {
        if (userId <= 0 || movieId <= 0 || snapshotRevision < 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive and revision nonnegative");
        }
        Objects.requireNonNull(userMean, "User mean must not be null");
        Objects.requireNonNull(predictedRating, "Prediction must not be null");
        Objects.requireNonNull(unclampedRating, "Unclamped prediction must not be null");
        contributions = List.copyOf(contributions);
        Objects.requireNonNull(fallbackReason, "Fallback reason must not be null");
    }

    /**
     * Stores each similar user's rating, average and similarity to explain their contribution.
     * A contribution is the similarity multiplied by how far the rating is from their average.
     */
    public record Contribution(int userId, int overlap, double similarity,
                               double rating, double userMean) {
        public double weightedDeviation() {
            return similarity * (rating - userMean);
        }
    }

    /** Explains why we used the popularity baseline. With no ratings, we cant give a score. */
    public enum FallbackReason {
        NONE,
        NO_TRAINING_RATINGS,
        UNKNOWN_USER,
        INSUFFICIENT_HISTORY,
        NO_ELIGIBLE_NEIGHBOURS,
        NO_RATING_SUPPORT
    }
}
