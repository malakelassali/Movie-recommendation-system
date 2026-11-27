package com.movierecommender.recommendation.similarity;

import java.util.Map;

public interface Similarity {
    double calculate(Map<Integer, Double> left, Map<Integer, Double> right);
}
