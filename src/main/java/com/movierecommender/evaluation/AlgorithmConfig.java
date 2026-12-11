package com.movierecommender.evaluation;

import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TrainingConfig;

import java.util.Objects;

/** Settings to compare for each method. */
public sealed interface AlgorithmConfig {
    enum Method {
        BASELINE, USER_COSINE, USER_PEARSON, ITEM_COSINE, ITEM_PEARSON, MATRIX_FACTORIZATION
    }

    Method algorithm();

    record Baseline(double smoothing) implements AlgorithmConfig {
        public Baseline {
            checkSmoothing(smoothing);
        }

        @Override
        public Method algorithm() {
            return Method.BASELINE;
        }
    }

    record UserBased(ItemSimilarityConfig.Metric metric, int maxNeighbours,
                     int minOverlap, double smoothing) implements AlgorithmConfig {
        public UserBased {
            Objects.requireNonNull(metric);
            checkSmoothing(smoothing);
            if (maxNeighbours <= 0 || minOverlap <= 0) {
                throw new IllegalArgumentException("Neighbour limit and overlap must be positive");
            }
        }

        @Override
        public Method algorithm() {
            return metric == ItemSimilarityConfig.Metric.COSINE ? Method.USER_COSINE : Method.USER_PEARSON;
        }
    }

    record ItemBased(ItemSimilarityConfig similarities, int maxNeighbours,
                     double smoothing) implements AlgorithmConfig {
        public ItemBased {
            Objects.requireNonNull(similarities);
            checkSmoothing(smoothing);
            if (maxNeighbours <= 0 || maxNeighbours > similarities.neighbourPoolSize()) {
                throw new IllegalArgumentException("Neighbour limit must be positive and fit within the pool");
            }
        }

        @Override
        public Method algorithm() {
            return similarities.metric() == ItemSimilarityConfig.Metric.COSINE ? Method.ITEM_COSINE : Method.ITEM_PEARSON;
        }
    }

    record MatrixFactorization(TrainingConfig training) implements AlgorithmConfig {
        public MatrixFactorization {
            Objects.requireNonNull(training);
        }

        @Override
        public Method algorithm() {
            return Method.MATRIX_FACTORIZATION;
        }
    }

    private static void checkSmoothing(double smoothing) {
        if (!Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Smoothing must be finite and nonnegative");
        }
    }
}
