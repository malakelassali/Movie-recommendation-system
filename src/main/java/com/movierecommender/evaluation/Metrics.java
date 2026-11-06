package com.movierecommender.evaluation;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class Metrics {
    private Metrics() {}

    /**
     * Inputs must be aligned, nonempty and finite, with finite representable differences.
     * No clipping is applied. Scaled squared errors avoid overflow and underflow.
     */
    public static double rmse(List<Double> actual, List<Double> predicted) {
        Objects.requireNonNull(actual, "Actual ratings must not be null");
        Objects.requireNonNull(predicted, "Predictions must not be null");
        if (actual.isEmpty() || actual.size() != predicted.size()) {
            throw new IllegalArgumentException("Rating lists must be nonempty and have equal sizes");
        }
        Iterator<Double> actualValues= actual.iterator();
        Iterator<Double> predictions= predicted.iterator();
        double largestError= 0;
        double scaledSquares= 0;
        while (actualValues.hasNext()) {
            double error= finite(actualValues.next()) - finite(predictions.next());
            if (!Double.isFinite(error)) {
                throw new IllegalArgumentException("Prediction error must be finite");
            }
            double magnitude= Math.abs(error);
            if (magnitude > largestError) {
                // Rescale the accumulated squares when a larger error is encountered.
                double ratio= largestError / magnitude;
                scaledSquares= 1 + scaledSquares * ratio * ratio;
                largestError= magnitude;
            } else if (largestError != 0) {
                double ratio= magnitude / largestError;
                scaledSquares+= ratio * ratio;
            }
        }
        return largestError == 0 ? 0 : largestError * Math.sqrt(scaledSquares / actual.size());
    }

    /**
     * Hits among the first k results divided by k, even when fewer than k are returned.
     * Recommendations must be distinct positive movie IDs. The caller supplies
     * held-out relevant IDs; this function does not infer relevance from scores.
     */
    public static double precisionAtK(List<Integer> recommended, Set<Integer> relevant, int k) {
        Objects.requireNonNull(recommended, "Recommendations must not be null");
        Objects.requireNonNull(relevant, "Relevant movies must not be null");
        if (k <= 0) {
            throw new IllegalArgumentException("k must be positive");
        }
        relevant.forEach(Metrics::validateMovieId);
        Set<Integer> seen= new HashSet<>();
        int hits= 0;
        int position= 0;
        for (Integer movieId : recommended) {
            validateMovieId(movieId);
            if (!seen.add(movieId)) {
                throw new IllegalArgumentException("Recommendations must have distinct movie IDs");
            }
            if (position < k && relevant.contains(movieId)) {
                hits++;
            }
            position++;
        }
        return (double) hits / k;
    }

    private static double finite(Double value) {
        if (value == null || !Double.isFinite(value)) {
            throw new IllegalArgumentException("Ratings and predictions must be finite numbers");
        }
        return value;
    }

    private static void validateMovieId(Integer id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Movie IDs must be positive");
        }
    }
}
