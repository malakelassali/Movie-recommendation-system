package com.movierecommender.recommendation.similarity;

import java.util.Map;

// Strategy: switch between cosine and Pearson.
public interface Similarity {
    double calculate(Map<Integer, Double> left, Map<Integer, Double> right);
}
