package com.movierecommender.recommendation;

import java.util.Objects;
import java.util.OptionalDouble;

/** Actual score components; latent interactions have no assigned genre or neighbour meaning. */
public record MatrixFactorizationPrediction(int userId, int movieId, long snapshotRevision,
                                            OptionalDouble globalMean, OptionalDouble userBias,
                                            OptionalDouble movieBias, OptionalDouble latentInteraction,
                                            OptionalDouble unclampedRating, OptionalDouble predictedRating,
                                            FallbackReason fallbackReason) {
    public enum FallbackReason {
        NONE, NO_TRAINING_RATINGS, UNKNOWN_USER, UNKNOWN_MOVIE
    }

    public MatrixFactorizationPrediction {
        Objects.requireNonNull(fallbackReason, "Fallback reason must not be null");
        for (OptionalDouble value : new OptionalDouble[]{globalMean, userBias, movieBias,
                latentInteraction, unclampedRating, predictedRating}) {
            Objects.requireNonNull(value, "Score components must not be null");
            if (value.isPresent() && !Double.isFinite(value.orElseThrow())) {
                throw new IllegalArgumentException("Score components must be finite");
            }
        }
        if (userId <= 0 || movieId <= 0 || snapshotRevision < 0) {
            throw new IllegalArgumentException("IDs must be positive and revision nonnegative");
        }
        if (predictedRating.isPresent() && (predictedRating.orElseThrow() < 1
                || predictedRating.orElseThrow() > 5)) {
            throw new IllegalArgumentException("Predicted rating must be between 1 and 5");
        }
        if (fallbackReason == FallbackReason.NONE) {
            if (globalMean.isEmpty() || userBias.isEmpty() || movieBias.isEmpty()
                    || latentInteraction.isEmpty() || unclampedRating.isEmpty() || predictedRating.isEmpty()) {
                throw new IllegalArgumentException("Model predictions require all score components");
            }
        } else if (userBias.isPresent() || movieBias.isPresent() || latentInteraction.isPresent()
                || unclampedRating.isPresent()
                || (fallbackReason == FallbackReason.NO_TRAINING_RATINGS
                    ? globalMean.isPresent() || predictedRating.isPresent()
                    : globalMean.isEmpty() || predictedRating.isEmpty())) {
            throw new IllegalArgumentException("Fallback components must match the fallback reason");
        }
    }
}
