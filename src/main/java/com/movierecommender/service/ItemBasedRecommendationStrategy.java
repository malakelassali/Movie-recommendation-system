package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.ScoredMovie;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

// Adapter: turn item-based predictions into screen results.
public final class ItemBasedRecommendationStrategy implements RecommendationStrategy {
    private final String name;
    private final ItemSimilarityConfig config;
    private final int maxNeighbours;
    private final double smoothing;
    private final ItemSimilarityStore similarities;

    public ItemBasedRecommendationStrategy(String name, ItemSimilarityConfig config, int maxNeighbours, double smoothing) {
        this(name, config, maxNeighbours, smoothing, new ItemSimilarityStore());
    }

    // Dependency injection: share saved similarities between methods.
    public ItemBasedRecommendationStrategy(String name, ItemSimilarityConfig config, int maxNeighbours,
                                           double smoothing, ItemSimilarityStore similarities) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Method name must not be blank");
        }
        this.config= Objects.requireNonNull(config);
        if (maxNeighbours <= 0 || maxNeighbours > config.neighbourPoolSize()
                || !Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Invalid neighbour limit or smoothing");
        }
        this.name= name;
        this.maxNeighbours= maxNeighbours;
        this.smoothing= smoothing;
        this.similarities= Objects.requireNonNull(similarities);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(catalogue);
        if (userId <= 0 || limit < 0) {
            throw new IllegalArgumentException("User ID must be positive and limit nonnegative");
        }
        if (limit == 0 || snapshot.globalMean().isEmpty()) {
            return List.of();
        }
        var movies= catalogue.stream().collect(Collectors.toMap(Movie::id, Function.identity()));
        if (movies.keySet().stream().allMatch(snapshot.ratingsByUser(userId)::containsKey)) {
            return List.of();
        }
        var neighbours= similarities.getOrBuild(snapshot, config);
        var engine= new ItemBasedRecommender(snapshot, neighbours, maxNeighbours, smoothing);
        return engine.recommendWithExplanations(userId, movies.keySet(), limit).stream().map(prediction ->
                new RecommendationItem(movies.get(prediction.movieId()),
                        new ScoredMovie(prediction.movieId(), prediction.predictedRating().orElseThrow()),
                        ExplanationFormatter.format(Explanation.from(name, prediction)))).toList();
    }
}
