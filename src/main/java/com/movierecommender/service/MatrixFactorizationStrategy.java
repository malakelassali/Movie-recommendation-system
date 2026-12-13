package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.MatrixFactorizationPrediction;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.ScoredMovie;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class MatrixFactorizationStrategy implements RecommendationStrategy {
    private final Supplier<MatrixFactorizationRecommender> completedModel;

    public MatrixFactorizationStrategy(Supplier<MatrixFactorizationRecommender> completedModel) {
        this.completedModel = completedModel;
    }

    @Override
    public String name() {
        return "Matrix factorization";
    }

    @Override
    public List<RecommendationItem> recommend(
            RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit
    ) {
        return rank(snapshot, catalogue, userId, limit).items();
    }

    @Override
    public Ranking rank(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        var model = completedModel.get();
        if (model == null) {
            throw new ModelUnavailableException("Open Training and train a model first.");
        }
        var movies = catalogue.stream().collect(Collectors.toMap(Movie::id, Function.identity()));
        var rated = snapshot.ratingsByUser(userId);
        var candidates = movies.keySet().stream().filter(id -> !rated.containsKey(id)).toList();
        var items = model.recommendWithExplanations(userId, candidates, limit).stream()
                .map(prediction -> new RecommendationItem(
                        movies.get(prediction.movieId()),
                        new ScoredMovie(prediction.movieId(), prediction.predictedRating().orElseThrow()),
                        explain(prediction, model.selectedEpoch())))
                .toList();
        return new Ranking(model.snapshotRevision(), items);
    }

    private RecommendationExplanation explain(MatrixFactorizationPrediction score, int epoch) {
        String model = "Trained on ratings revision " + score.snapshotRevision() + ", epoch " + epoch;
        if (score.fallbackReason() != MatrixFactorizationPrediction.FallbackReason.NONE) {
            String reason = switch (score.fallbackReason()) {
                case UNKNOWN_USER -> "This profile had no ratings in the training data.";
                case UNKNOWN_MOVIE -> "This movie had no ratings in the training data.";
                case NO_TRAINING_RATINGS -> "The model has no training ratings.";
                case NONE -> throw new IllegalStateException();
            };
            return new RecommendationExplanation("Community baseline", List.of(model, reason), true);
        }

        return new RecommendationExplanation("Matrix factorization estimate", List.of(
                model,
                String.format(Locale.ROOT, "Community mean: %.3f", score.globalMean().orElseThrow()),
                String.format(Locale.ROOT, "Profile adjustment: %+.3f", score.userBias().orElseThrow()),
                String.format(Locale.ROOT, "Movie adjustment: %+.3f", score.movieBias().orElseThrow()),
                String.format(Locale.ROOT, "Learned profile-movie interaction: %+.3f",
                        score.latentInteraction().orElseThrow()),
                String.format(Locale.ROOT, "Estimate before limiting to 1 to 5: %.3f",
                        score.unclampedRating().orElseThrow())
        ), false);
    }

    public static final class ModelUnavailableException extends IllegalStateException {
        private ModelUnavailableException(String message) {
            super(message);
        }
    }
}
