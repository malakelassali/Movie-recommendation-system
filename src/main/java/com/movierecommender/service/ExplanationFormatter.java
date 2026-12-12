package com.movierecommender.service;

import com.movierecommender.recommendation.Explanation;

import java.util.ArrayList;
import java.util.Locale;

final class ExplanationFormatter {
    private ExplanationFormatter() {}

    static RecommendationExplanation format(Explanation evidence) {
        var facts= new ArrayList<String>();
        facts.add("Ratings snapshot: " + evidence.snapshotRevision());
        evidence.predictedRating().ifPresent(score -> facts.add(number("Final estimate", score)));
        if (evidence.fallbackReason() != Explanation.FallbackReason.NONE) {
            facts.add("Fallback reason: " + evidence.fallbackReason());
            String summary= switch (evidence.fallbackReason()) {
                case NO_TRAINING_RATINGS -> "There are no ratings available yet.";
                case UNKNOWN_USER -> "This profile has no ratings in this model. Community ratings supply the estimate.";
                case UNKNOWN_MOVIE -> "This movie was not in the training ratings. The overall average supplies the estimate.";
                case INSUFFICIENT_HISTORY -> "More profile ratings are needed. Community ratings supply the estimate.";
                case NO_ELIGIBLE_NEIGHBOURS -> "No neighbours meet the requirements. Community ratings supply the estimate.";
                case NO_RATING_SUPPORT -> "The selected neighbours cannot support this movie. Community ratings supply the estimate.";
                case MODEL_NOT_TRAINED -> "Using community ratings until a model is trained.";
                case NONE -> throw new IllegalStateException("Expected a fallback reason");
            };
            return new RecommendationExplanation(summary, facts, evidence);
        }
        evidence.unclampedRating().ifPresent(score -> facts.add(number("Score before clamping", score)));
        if (evidence.kind() == Explanation.Kind.MATRIX_FACTORIZATION) {
            var components= evidence.factors().orElseThrow();
            facts.add(number("Overall training average", components.globalMean()));
            facts.add(number("User adjustment", components.userBias()));
            facts.add(number("Movie adjustment", components.movieBias()));
            facts.add(number("Factor interaction", components.latentInteraction()));
            facts.add("These factors are model values, not genre labels or similar users.");
            return new RecommendationExplanation("Estimated from user and movie factors.", facts, evidence);
        }
        facts.add(number("Movie training mean", evidence.referenceMean().orElseThrow()));
        for (var contribution : evidence.contributions()) {
            facts.add(String.format(Locale.ROOT,
                    "Rated movie #%d · shared users: %d · similarity: %.3f"
                            + " · your rating: %.1f · movie mean: %.3f · weighted deviation: %+.3f",
                    contribution.sourceId(), contribution.overlap(), contribution.similarity(),
                    contribution.rating(), contribution.mean(), contribution.weightedDeviation()));
        }
        if (!evidence.supportingContributions().isEmpty()) {
            facts.add("Positive supporting movies: " + evidence.supportingContributions().stream()
                    .map(value -> "#" + value.sourceId()).collect(java.util.stream.Collectors.joining(", ")));
        }
        facts.add("Unclamped score = movie mean + sum(weighted deviations) / sum(similarities).");
        return new RecommendationExplanation("Estimated using " + evidence.contributions().size()
                + " movies you rated.", facts, evidence);
    }

    private static String number(String label, double value) {
        return String.format(Locale.ROOT, "%s: %.3f", label, value);
    }
}
