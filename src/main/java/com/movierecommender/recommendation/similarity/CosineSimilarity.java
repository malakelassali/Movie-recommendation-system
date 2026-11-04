package com.movierecommender.recommendation.similarity;

import java.util.Map;

public final class CosineSimilarity implements Similarity {
    @Override
    public double calculate(Map<Integer, Double> left, Map<Integer, Double> right) {
        double product = 0;
        double leftSquared = 0;
        double rightSquared = 0;
        for (int key : SimilaritySupport.commonKeys(left, right)) {
            double x = left.get(key);
            double y = right.get(key);
            product += x * y;
            leftSquared += x * x;
            rightSquared += y * y;
        }
        double denominator = Math.sqrt(leftSquared) * Math.sqrt(rightSquared);
        return denominator == 0 ? 0 : Math.clamp(product / denominator, -1.0, 1.0);
    }
}
