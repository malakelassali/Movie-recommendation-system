package com.movierecommender.service;

import com.movierecommender.recommendation.Explanation;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record RecommendationExplanation(String summary, List<String> facts, boolean fallback,
                                         Optional<Explanation> evidence) {
    public RecommendationExplanation {
        Objects.requireNonNull(summary);
        facts = List.copyOf(facts);
        Objects.requireNonNull(evidence);
        if (evidence.isPresent() && fallback != (evidence.orElseThrow().fallbackReason() != Explanation.FallbackReason.NONE)) {
            throw new IllegalArgumentException("Fallback label must match the scoring evidence");
        }
    }

    public RecommendationExplanation(String summary, List<String> facts, boolean fallback) {
        this(summary, facts, fallback, Optional.empty());
    }

    public RecommendationExplanation(String summary, List<String> facts, Explanation evidence) {
        this(summary, facts, evidence.fallbackReason() != Explanation.FallbackReason.NONE, Optional.of(evidence));
    }
}
