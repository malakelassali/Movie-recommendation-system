package com.movierecommender.evaluation;

import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

public record EvaluationResult(AlgorithmConfig.Method algorithm, ValidationTrial selection,
                                List<ValidationTrial> trials, int testRatings, double rmse,
                                OptionalDouble precisionAt10, int eligibleUsers, int fallbackCount,
                                long tuningNanos, long trainingNanos, long scoringNanos) {
    public EvaluationResult {
        Objects.requireNonNull(algorithm);
        Objects.requireNonNull(selection);
        Objects.requireNonNull(precisionAt10);
        trials= List.copyOf(trials);
        if (algorithm != selection.config().algorithm() || !trials.contains(selection)
                || testRatings <= 0 || !Double.isFinite(rmse) || rmse < 0 || eligibleUsers < 0
                || fallbackCount < 0 || fallbackCount > testRatings
                || tuningNanos < 0 || trainingNanos < 0 || scoringNanos < 0
                || precisionAt10.isPresent() != (eligibleUsers > 0)
                || (precisionAt10.isPresent() && (!Double.isFinite(precisionAt10.orElseThrow())
                    || precisionAt10.orElseThrow() < 0 || precisionAt10.orElseThrow() > 1))) {
            throw new IllegalArgumentException("Invalid evaluation result");
        }
    }

    /** Baseline predictions are not counted as fallbacks. */
    public double fallbackRate() {
        return (double) fallbackCount / testRatings;
    }

    /** Use -1 without SGD, or 0 for the starting model. */
    public record ValidationTrial(AlgorithmConfig config, double rmse, int selectedEpochs, OptionalDouble precisionAt10) {
        public ValidationTrial(AlgorithmConfig config, double rmse, int selectedEpochs) {
            this(config, rmse, selectedEpochs, OptionalDouble.empty());
        }

        public ValidationTrial {
            Objects.requireNonNull(config);
            Objects.requireNonNull(precisionAt10);
            if (precisionAt10.isPresent()) {
                double precision= precisionAt10.getAsDouble();
                if (!Double.isFinite(precision) || precision < 0 || precision > 1) {
                    throw new IllegalArgumentException("Invalid validation precision");
                }
            }
            if (!Double.isFinite(rmse) || rmse < 0 || selectedEpochs < -1
                    || (config instanceof AlgorithmConfig.MatrixFactorization mf
                        ? selectedEpochs < 0 || selectedEpochs > mf.training().maxEpochs()
                        : selectedEpochs != -1)) {
                throw new IllegalArgumentException("Invalid validation trial");
            }
        }
    }
}
