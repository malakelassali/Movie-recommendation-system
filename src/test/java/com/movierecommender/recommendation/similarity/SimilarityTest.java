package com.movierecommender.recommendation.similarity;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SimilarityTest {
    private static final double TOLERANCE = 1e-12;
    private final Similarity cosine = new CosineSimilarity();
    private final Similarity pearson = new PearsonSimilarity();

    @Test
    void identicalNonconstantVectorsHaveSimilarityOne() {
        Map<Integer, Double> vector = Map.of(1, 1.0, 2, 2.0, 3, 3.0);
        assertEquals(1, cosine.calculate(vector, vector), TOLERANCE);
        assertEquals(1, pearson.calculate(vector, vector), TOLERANCE);
    }

    @Test
    void oppositePreferencesHaveNegativePearsonButPositiveRawCosine() {
        Map<Integer, Double> left = Map.of(1, 1.0, 2, 2.0, 3, 3.0);
        Map<Integer, Double> right = Map.of(1, 3.0, 2, 2.0, 3, 1.0);
        // Dot product 10; squared norms 14 each. Pearson deviations are opposite.
        assertEquals(5.0 / 7, cosine.calculate(left, right), TOLERANCE);
        assertEquals(-1, pearson.calculate(left, right), TOLERANCE);
    }

    @Test
    void unsharedRatingsDoNotChangeSimilarityOrOverlapMeans() {
        Map<Integer, Double> left = Map.of(1, 1.0, 2, 3.0, 90, 5.0);
        Map<Integer, Double> right = Map.of(1, 2.0, 2, 4.0, 99, 1.0);
        assertEquals(14 / Math.sqrt(200), cosine.calculate(left, right), TOLERANCE);
        assertEquals(1, pearson.calculate(left, right), TOLERANCE);
    }

    @Test
    void noOverlapOrAnEmptyVectorHasSimilarityZero() {
        for (Similarity metric : List.of(cosine, pearson)) {
            assertEquals(0, metric.calculate(Map.of(1, 5.0), Map.of(2, 5.0)));
            assertEquals(0, metric.calculate(Map.of(), Map.of(1, 5.0)));
        }
    }

    @Test
    void constantVectorsAndASingleSharedRatingHaveUndefinedPearsonHandledAsZero() {
        assertEquals(0, pearson.calculate(Map.of(1, 3.0, 2, 3.0), Map.of(1, 1.0, 2, 5.0)));
        assertEquals(0, pearson.calculate(Map.of(1, 3.0), Map.of(1, 5.0)));
    }

    @Test
    void cosineWithZeroNormReturnsZero() {
        assertEquals(0, cosine.calculate(Map.of(1, 0.0), Map.of(1, 5.0)));
    }

    @Test
    void similaritiesAreSymmetric() {
        Map<Integer, Double> left = Map.of(1, 5.0, 2, 2.0, 3, 1.0);
        Map<Integer, Double> right = Map.of(1, 3.0, 2, 1.0, 3, 4.0);
        for (Similarity metric : List.of(cosine, pearson)) {
            assertEquals(metric.calculate(left, right), metric.calculate(right, left), TOLERANCE);
        }
    }

    @Test
    void rejectsNonfiniteValues() {
        for (Similarity metric : List.of(cosine, pearson)) {
            assertThrows(IllegalArgumentException.class,
                    () -> metric.calculate(Map.of(1, Double.NaN), Map.of(1, 3.0)));
            assertThrows(IllegalArgumentException.class,
                    () -> metric.calculate(Map.of(1, Double.POSITIVE_INFINITY), Map.of(1, 3.0)));
        }
    }
}
