package com.movierecommender.recommendation;

/** Hyperparameters shared by training, evaluation and application services. */
public record TrainingConfig(int factors, double learningRate, double regularization,
                             int maxEpochs, long seed, double fallbackSmoothing) {
    public TrainingConfig {
        if (factors <= 0 || maxEpochs <= 0) {
            throw new IllegalArgumentException("Factor and epoch counts must be positive");
        }
        if (!Double.isFinite(learningRate) || learningRate <= 0) {
            throw new IllegalArgumentException("Learning rate must be finite and positive");
        }
        if (!Double.isFinite(regularization) || regularization < 0
                || !Double.isFinite(fallbackSmoothing) || fallbackSmoothing < 0) {
            throw new IllegalArgumentException("Regularization and smoothing must be finite and nonnegative");
        }
    }

    public static TrainingConfig defaults() {
        return new TrainingConfig(20, 0.005, 0.02, 50, 42, 10);
    }
}
