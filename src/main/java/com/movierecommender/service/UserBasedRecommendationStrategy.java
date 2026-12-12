package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.ScoredMovie;
import com.movierecommender.recommendation.UserBasedPrediction;
import com.movierecommender.recommendation.UserBasedRecommender;
import com.movierecommender.recommendation.similarity.Similarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

// Adapter: turn user-based predictions into screen results.
public final class UserBasedRecommendationStrategy implements RecommendationStrategy {
    private final String name;
    private final Similarity similarity;
    private final int maxNeighbours;
    private final int minOverlap;
    private final double smoothing;

    public UserBasedRecommendationStrategy(
            String name,
            Similarity similarity,
            int maxNeighbours,
            int minOverlap,
            double smoothing
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Recommendation name must not be blank");
        }
        if (maxNeighbours <= 0 || minOverlap <= 0) {
            throw new IllegalArgumentException("Neighbour limit and minimum overlap must be positive");
        }
        if (!Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Smoothing must be finite and nonnegative");
        }
        this.name = name;
        this.similarity = Objects.requireNonNull(similarity);
        this.maxNeighbours = maxNeighbours;
        this.minOverlap = minOverlap;
        this.smoothing = smoothing;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public List<RecommendationItem> recommend(
            RatingSnapshot snapshot,
            List<Movie> catalogue,
            int userId,
            int limit
    ) {
        Map<Integer, Movie> movies = catalogue.stream()
                .collect(Collectors.toMap(Movie::id, Function.identity()));
        var engine = new UserBasedRecommender(
                snapshot, similarity, maxNeighbours, minOverlap, smoothing
        );
        return engine.recommendWithExplanations(userId, movies.keySet(), limit).stream()
                .map(prediction -> new RecommendationItem(
                        movies.get(prediction.movieId()),
                        new ScoredMovie(prediction.movieId(),
                                prediction.predictedRating().orElseThrow()),
                        explanation(prediction)
                ))
                .toList();
    }

    private RecommendationExplanation explanation(UserBasedPrediction prediction) {
        var evidence = Explanation.from(name, prediction);
        var facts = new ArrayList<String>();
        facts.add("Ratings snapshot: " + prediction.snapshotRevision());
        facts.add(String.format(Locale.ROOT, "Final estimate: %.3f / 5",
                prediction.predictedRating().orElseThrow()));

        if (prediction.fallbackReason() != UserBasedPrediction.FallbackReason.NONE) {
            facts.add("Fallback reason: " + prediction.fallbackReason());
            return new RecommendationExplanation(fallbackSummary(prediction.fallbackReason()), facts, evidence);
        }

        facts.add(String.format(Locale.ROOT, "Your training mean: %.3f",
                prediction.userMean().orElseThrow()));
        facts.add(String.format(Locale.ROOT, "Score before clamping: %.3f",
                prediction.unclampedRating().orElseThrow()));

        for (var contribution : prediction.contributions()) {
            facts.add(String.format(Locale.ROOT,
                    "Similar user #%d · shared movies: %d · similarity: %.3f"
                            + " · movie rating: %.1f · user mean: %.3f · weighted deviation: %+.3f",
                    contribution.userId(), contribution.overlap(), contribution.similarity(),
                    contribution.rating(), contribution.userMean(), contribution.weightedDeviation()));
        }
        facts.add("Unclamped score = your mean + sum(weighted deviations) / sum(similarities).");

        return new RecommendationExplanation(
                "Estimated using " + prediction.contributions().size()
                        + " similar users and their rating deviations.",
                facts,
                evidence
        );
    }

    private String fallbackSummary(UserBasedPrediction.FallbackReason reason) {
        return switch (reason) {
            case NO_TRAINING_RATINGS -> "There are no observed ratings available.";
            case UNKNOWN_USER -> "This profile has no ratings in this snapshot. The community baseline supplies the estimate.";
            case INSUFFICIENT_HISTORY -> "This profile needs at least " + minOverlap
                    + " ratings for neighbour comparisons. The community baseline supplies the estimate.";
            case NO_ELIGIBLE_NEIGHBOURS -> "No users meet the similarity and overlap requirements. The community baseline supplies the estimate.";
            case NO_RATING_SUPPORT -> "No eligible similar user rated this movie. The community baseline supplies the estimate.";
            case NONE -> throw new IllegalArgumentException("A fallback reason is required");
        };
    }
}
