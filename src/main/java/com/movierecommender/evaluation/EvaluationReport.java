package com.movierecommender.evaluation;

import java.util.List;
import java.util.Objects;

public record EvaluationReport(int schemaVersion, EvaluationDataset.Manifest dataset,
                                EvaluationConfig config, SplitManifest split, String commitId,
                                boolean workingTreeDirty, List<Integer> eligibleUserIds,
                                List<EvaluationResult> results) {
    public EvaluationReport {
        Objects.requireNonNull(dataset);
        Objects.requireNonNull(config);
        Objects.requireNonNull(split);
        if (schemaVersion != 1 || commitId == null || commitId.isBlank()) {
            throw new IllegalArgumentException("Report version must be 1 and commit ID must not be blank");
        }
        eligibleUserIds= List.copyOf(eligibleUserIds);
        results= List.copyOf(results);
    }

    public record SplitManifest(String protocol, long seed, double validationFraction,
                                String outerTrainingSha256, String innerTrainingSha256,
                                String validationSha256, long outerTrainingRevision,
                                long innerTrainingRevision, int outerTrainingRatings,
                                int innerTrainingRatings, int validationRatings,
                                int precisionK, int relevanceThreshold) {}
}
