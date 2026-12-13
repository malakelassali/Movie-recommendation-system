package com.movierecommender.evaluation;

import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TrainingConfig;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;

public record EvaluationConfig(double validationFraction, long splitSeed, List<AlgorithmConfig> candidates) {
    public EvaluationConfig {
        if (!Double.isFinite(validationFraction) || validationFraction <= 0 || validationFraction >= 1) {
            throw new IllegalArgumentException("Validation fraction must be between zero and one");
        }
        candidates= List.copyOf(candidates);
        var methods= EnumSet.noneOf(AlgorithmConfig.Method.class);
        candidates.forEach(candidate -> methods.add(candidate.algorithm()));
        if (!methods.equals(EnumSet.allOf(AlgorithmConfig.Method.class))) {
            throw new IllegalArgumentException("Supply candidates for all five configurations and the baseline");
        }
        if (new HashSet<>(candidates).size() != candidates.size()) {
            throw new IllegalArgumentException("Duplicate candidate settings are not allowed");
        }
    }

    /** Starting settings for comparison. */
    public static EvaluationConfig defaults() {
        var candidates= new ArrayList<AlgorithmConfig>();
        candidates.add(new AlgorithmConfig.Baseline(0));
        candidates.add(new AlgorithmConfig.Baseline(10));
        for (var metric : ItemSimilarityConfig.Metric.values()) {
            for (int neighbours : List.of(10, 20)) {
                candidates.add(new AlgorithmConfig.UserBased(metric, neighbours, 2, 10));
                candidates.add(new AlgorithmConfig.ItemBased(new ItemSimilarityConfig(metric, 100, 2), neighbours, 10));
            }
        }
        for (int factors : List.of(10, 20)) {
            candidates.add(new AlgorithmConfig.MatrixFactorization(new TrainingConfig(factors, .005, .02, 50, 42, 10)));
        }
        return new EvaluationConfig(.1, 42, candidates);
    }
}
