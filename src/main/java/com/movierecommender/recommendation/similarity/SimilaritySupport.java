package com.movierecommender.recommendation.similarity;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

final class SimilaritySupport {
    private SimilaritySupport() {}

    static Set<Integer> commonKeys(Map<Integer, Double> left, Map<Integer, Double> right) {
        validate(left);
        validate(right);
        Set<Integer> common = new TreeSet<>(left.keySet());
        common.retainAll(right.keySet());
        return common;
    }

    private static void validate(Map<Integer, Double> vector) {
        Objects.requireNonNull(vector, "Vector must not be null");
        vector.forEach((key, value) -> {
            if (key == null || value == null || !Double.isFinite(value)) {
                throw new IllegalArgumentException("Coordinates must have nonnull keys and finite values");
            }
        });
    }
}
