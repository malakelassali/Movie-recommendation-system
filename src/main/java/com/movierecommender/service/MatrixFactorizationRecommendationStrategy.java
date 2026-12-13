package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.PopularityBaseline;
import com.movierecommender.recommendation.ScoredMovie;
import com.movierecommender.recommendation.TrainingConfig;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

// Adapter: use a stored model or an explicit baseline fallback.
public final class MatrixFactorizationRecommendationStrategy implements RecommendationStrategy {
    private final String name;
    private final Function<RatingSnapshot, Optional<MatrixFactorizationRecommender>> models;
    private final double smoothing;

    public MatrixFactorizationRecommendationStrategy(String name, MatrixFactorizationModelStore store, TrainingConfig config) {
        this(name, autoTrain(store, config), config.fallbackSmoothing());
    }

    public MatrixFactorizationRecommendationStrategy(String name,
                                                      Supplier<Optional<MatrixFactorizationRecommender>> models,
                                                      double smoothing) {
        this(name, supplied(models), smoothing);
    }

    private MatrixFactorizationRecommendationStrategy(String name,
                                                       Function<RatingSnapshot, Optional<MatrixFactorizationRecommender>> models,
                                                       double smoothing) {
        if (name == null || name.isBlank() || !Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Method name and smoothing must be valid");
        }
        this.name= name;
        this.models= models;
        this.smoothing= smoothing;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        return rank(snapshot, catalogue, userId, limit).items();
    }

    @Override
    public Ranking rank(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(catalogue);
        if (userId <= 0 || limit < 0) {
            throw new IllegalArgumentException("User ID must be positive and limit nonnegative");
        }
        if (limit == 0 || snapshot.globalMean().isEmpty()) {
            return new Ranking(snapshot.revision(), List.of());
        }
        var movies= catalogue.stream().filter(movie -> !snapshot.ratingsByUser(userId).containsKey(movie.id()))
                .collect(Collectors.toMap(Movie::id, Function.identity()));
        if (movies.isEmpty()) {
            return new Ranking(snapshot.revision(), List.of());
        }
        var model= Objects.requireNonNull(models.apply(snapshot)).filter(value -> !value.cancelled());
        if (model.isEmpty()) {
            var items= new PopularityBaseline(snapshot, smoothing).recommend(userId, movies.keySet(), limit).stream()
                    .map(score -> new RecommendationItem(movies.get(score.movieId()), score,
                            ExplanationFormatter.format(Explanation.untrained(name, userId, score.movieId(), snapshot,
                                    OptionalDouble.of(score.predictedRating()))))).toList();
            return new Ranking(snapshot.revision(), items);
        }
        var items= model.orElseThrow().recommendWithExplanations(userId, movies.keySet(), limit).stream()
                .map(prediction -> new RecommendationItem(movies.get(prediction.movieId()),
                        new ScoredMovie(prediction.movieId(), prediction.predictedRating().orElseThrow()),
                        ExplanationFormatter.format(Explanation.from(name, prediction)))).toList();
        return new Ranking(model.orElseThrow().snapshotRevision(), items);
    }

    private static Function<RatingSnapshot, Optional<MatrixFactorizationRecommender>> autoTrain(
            MatrixFactorizationModelStore store, TrainingConfig config) {
        Objects.requireNonNull(store);
        Objects.requireNonNull(config);
        return snapshot -> Optional.of(store.getOrTrain(snapshot, config));
    }

    private static Function<RatingSnapshot, Optional<MatrixFactorizationRecommender>> supplied(
            Supplier<Optional<MatrixFactorizationRecommender>> models) {
        Objects.requireNonNull(models);
        return snapshot -> models.get();
    }
}
