package com.movierecommender.service;

import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;

import java.util.List;
import java.util.Objects;

// Factory: register the available recommendation methods.
public final class RecommendationMethods {
    // Selected on validation in evaluation/reference.json.
    private static final TrainingConfig EVALUATED_TRAINING= new TrainingConfig(10, .005, .02, 33, 42, 10);

    private RecommendationMethods() {}

    public static List<RecommendationStrategy> defaults(MatrixFactorizationModelStore models) {
        return create(models, EVALUATED_TRAINING, 0);
    }

    public static List<RecommendationStrategy> defaults(MatrixFactorizationModelStore models, TrainingConfig training) {
        Objects.requireNonNull(training);
        return create(models, training, training.fallbackSmoothing());
    }

    private static List<RecommendationStrategy> create(MatrixFactorizationModelStore models,
                                                       TrainingConfig training, double baselineSmoothing) {
        Objects.requireNonNull(models);
        Objects.requireNonNull(training);
        double smoothing= training.fallbackSmoothing();
        var similarities= new ItemSimilarityStore();
        return List.of(new BaselineRecommendationStrategy(baselineSmoothing),
                new UserBasedRecommendationStrategy("User-based cosine", new CosineSimilarity(), 20, 2, smoothing),
                new UserBasedRecommendationStrategy("User-based Pearson", new PearsonSimilarity(), 20, 2, smoothing),
                new ItemBasedRecommendationStrategy("Item-based cosine",
                        new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 100, 2), 20, smoothing, similarities),
                new ItemBasedRecommendationStrategy("Item-based Pearson",
                        new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 100, 2), 20, smoothing, similarities),
                new MatrixFactorizationRecommendationStrategy("Matrix factorization", models, training));
    }
}
