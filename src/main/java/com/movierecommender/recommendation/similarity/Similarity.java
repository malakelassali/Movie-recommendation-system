package com.movierecommender.recommendation.similarity;

import java.util.Map;

/**
 * Similarity of sparse vectors on shared coordinates only. Keys identify movies
 * for user comparisons, or users for movie comparisons. All values must be finite.
 * No overlap or a zero denominator gives zero. Neighbour filtering and overlap
 * thresholds belong to the recommender, which can use the same metric in either direction.
 */
public interface Similarity {
    double calculate(Map<Integer, Double> left, Map<Integer, Double> right);
}
