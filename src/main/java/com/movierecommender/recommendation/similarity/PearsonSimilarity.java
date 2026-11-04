package com.movierecommender.recommendation.similarity;

import java.util.Map;
import java.util.Set;

/** Pearson centring uses each vector's mean over the common coordinates. */
public final class PearsonSimilarity implements Similarity {
    @Override
    public double calculate(Map<Integer, Double> left, Map<Integer, Double> right) {
        Set<Integer> common = SimilaritySupport.commonKeys(left, right);
        if (common.isEmpty()) {
            return 0;
        }
        double leftMean = common.stream().mapToDouble(left::get).average().orElseThrow();
        double rightMean = common.stream().mapToDouble(right::get).average().orElseThrow();
        double product = 0;
        double leftSquared = 0;
        double rightSquared = 0;
        for (int key : common) {
            double x = left.get(key) - leftMean;
            double y = right.get(key) - rightMean;
            product += x * y;
            leftSquared += x * x;
            rightSquared += y * y;
        }
        double denominator = Math.sqrt(leftSquared) * Math.sqrt(rightSquared);
        return denominator == 0 ? 0 : Math.clamp(product / denominator, -1.0, 1.0);
    }
}
