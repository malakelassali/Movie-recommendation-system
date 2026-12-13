package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

// Adapter: keep the Training screen connected to shared score evidence.
public final class MatrixFactorizationStrategy implements RecommendationStrategy {
    private final Supplier<MatrixFactorizationRecommender> completedModel;

    public MatrixFactorizationStrategy(Supplier<MatrixFactorizationRecommender> completedModel) {
        this.completedModel= Objects.requireNonNull(completedModel);
    }

    @Override
    public String name() {
        return "Matrix factorization";
    }

    @Override
    public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        return rank(snapshot, catalogue, userId, limit).items();
    }

    @Override
    public Ranking rank(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
        var model= completedModel.get();
        if (model == null) {
            throw new ModelUnavailableException("Open Training and train a model first.");
        }
        var adapter= new MatrixFactorizationRecommendationStrategy(name(), () -> Optional.of(model),
                model.config().fallbackSmoothing());
        return adapter.rank(snapshot, catalogue, userId, limit);
    }

    public static final class ModelUnavailableException extends IllegalStateException {
        private ModelUnavailableException(String message) {
            super(message);
        }
    }
}
