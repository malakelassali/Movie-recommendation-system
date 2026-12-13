package com.movierecommender.recommendation;

import java.util.Objects;
import java.util.OptionalDouble;

/** Errors measured after a complete epoch; training MSE excludes the regularization penalty. */
public record EpochStats(int epoch, double trainingMse, OptionalDouble validationRmse) {
    public EpochStats {
        Objects.requireNonNull(validationRmse, "Validation RMSE must not be null");
        if (epoch <= 0 || !Double.isFinite(trainingMse) || trainingMse < 0
                || (validationRmse.isPresent() && (!Double.isFinite(validationRmse.orElseThrow())
                || validationRmse.orElseThrow() < 0))) {
            throw new IllegalArgumentException("Epoch must be positive and errors finite and nonnegative");
        }
    }
}
