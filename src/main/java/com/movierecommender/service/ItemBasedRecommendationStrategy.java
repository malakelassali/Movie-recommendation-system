package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.ItemBasedPrediction;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.ScoredMovie;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class ItemBasedRecommendationStrategy implements RecommendationStrategy {
    private final ItemSimilarityConfig config;

    public ItemBasedRecommendationStrategy(ItemSimilarityConfig config) {
        this.config = java.util.Objects.requireNonNull(config);
    }

    @Override
    public String name() {
        return "Item-based " + config.metric().name().toLowerCase(Locale.ROOT);
    }

    @Override
    public List<RecommendationItem> recommend(
            RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit
    ) {
        var movies = catalogue.stream().collect(Collectors.toMap(Movie::id, Function.identity()));
        var engine = new ItemBasedRecommender(snapshot, config, 20, 10.0);
        return engine.recommendWithExplanations(userId, movies.keySet(), limit).stream()
                .map(prediction -> new RecommendationItem(
                        movies.get(prediction.movieId()),
                        new ScoredMovie(prediction.movieId(), prediction.predictedRating().orElseThrow()),
                        explain(prediction, movies)))
                .toList();
    }

    private RecommendationExplanation explain(ItemBasedPrediction prediction, Map<Integer, Movie> movies) {
        if (prediction.fallbackReason() != ItemBasedPrediction.FallbackReason.NONE) {
            String reason = switch (prediction.fallbackReason()) {
                case UNKNOWN_USER -> "This profile has no ratings in the current snapshot.";
                case UNKNOWN_MOVIE -> "This movie has no community ratings in the current snapshot.";
                case NO_ELIGIBLE_NEIGHBOURS -> "No movies met the similarity and overlap requirements.";
                case NO_RATING_SUPPORT -> "You have not rated any of this movie's eligible neighbours.";
                case NO_TRAINING_RATINGS -> "There are no ratings in the current snapshot.";
                case NONE -> throw new IllegalStateException();
            };
            return new RecommendationExplanation("Community baseline", List.of(reason), true);
        }

        var facts = new ArrayList<String>();
        facts.add(String.format(Locale.ROOT, "Community average: %.3f / 5",
                prediction.movieMean().orElseThrow()));
        for (var contribution : prediction.contributions()) {
            Movie rated = movies.get(contribution.movieId());
            String title = rated == null ? "Movie #" + contribution.movieId() : rated.title();
            facts.add(String.format(Locale.ROOT,
                    "%s: you rated %.0f/5, community average %.3f, similarity %.3f, "
                            + "%d shared raters, weighted contribution %+.3f",
                    title, contribution.rating(), contribution.movieMean(), contribution.similarity(),
                    contribution.overlap(), contribution.weightedDeviation()));
        }
        facts.add(String.format(Locale.ROOT, "Estimate before limiting to 1 to 5: %.3f",
                prediction.unclampedRating().orElseThrow()));
        return new RecommendationExplanation("Based on similar movies you rated", facts, false);
    }
}
