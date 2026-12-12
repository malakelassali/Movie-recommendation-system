package com.movierecommender.service;

import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;

import java.util.List;
import java.util.Objects;

// Factory: register the available recommendation methods.
public final class RecommendationMethods {
    private RecommendationMethods() {}

    public static List<RecommendationStrategy> defaults(MatrixFactorizationModelStore models, TrainingConfig training) {
        Objects.requireNonNull(models);
        Objects.requireNonNull(training);
        double smoothing= training.fallbackSmoothing();
        return List.of(new BaselineRecommendationStrategy(smoothing),
                new UserBasedRecommendationStrategy("User-based cosine", new CosineSimilarity(), 20, 2, smoothing),
                new UserBasedRecommendationStrategy("User-based Pearson", new PearsonSimilarity(), 20, 2, smoothing),
                new ItemBasedRecommendationStrategy("Item-based cosine",
                        new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 100, 2), 20, smoothing),
                new ItemBasedRecommendationStrategy("Item-based Pearson",
                        new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 100, 2), 20, smoothing),
                new MatrixFactorizationRecommendationStrategy("Matrix factorization", models, training));
    }
}
