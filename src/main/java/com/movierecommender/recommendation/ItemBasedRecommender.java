package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;

/** Predicts a rating using similar movies the user has already rated. */
public final class ItemBasedRecommender {
    private final RatingSnapshot training;
    private final ItemNeighbourSource neighbours;
    private final int maxNeighbours;
    private final PopularityBaseline baseline;

    public ItemBasedRecommender(RatingSnapshot training, ItemSimilarityConfig config,
                                int maxNeighbours, double smoothing) {
        this(training, new ItemSimilarityBuilder(training, config), maxNeighbours, smoothing);
    }

    // Dependency injection: receive the neighbour source.
    public ItemBasedRecommender(RatingSnapshot training, ItemNeighbourSource neighbours,
                                int maxNeighbours, double smoothing) {
        this.training= Objects.requireNonNull(training, "Training snapshot must not be null");
        this.neighbours= Objects.requireNonNull(neighbours, "Neighbour source must not be null");
        if (training.revision() != neighbours.snapshotRevision()) {
            throw new IllegalArgumentException("Neighbours must use the training snapshot revision");
        }
        if (maxNeighbours <= 0 || maxNeighbours > neighbours.config().neighbourPoolSize()) {
            throw new IllegalArgumentException("Neighbour limit must be positive and fit within the pool size");
        }
        this.maxNeighbours= maxNeighbours;
        baseline= new PopularityBaseline(training, smoothing);
    }

    public OptionalDouble predict(int userId, int movieId) {
        return predictWithExplanation(userId, movieId).predictedRating();
    }

    public ItemBasedPrediction predictWithExplanation(int userId, int movieId) {
        if (userId <= 0 || movieId <= 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive");
        }
        OptionalDouble movieMean= training.movieMean(movieId);
        Map<Integer, Double> ratings= training.ratingsByUser(userId);
        if (training.globalMean().isEmpty()) {
            return fallback(userId, movieId, movieMean, ItemBasedPrediction.FallbackReason.NO_TRAINING_RATINGS);
        }
        if (ratings.isEmpty()) {
            return fallback(userId, movieId, movieMean, ItemBasedPrediction.FallbackReason.UNKNOWN_USER);
        }
        if (movieMean.isEmpty()) {
            return fallback(userId, movieId, movieMean, ItemBasedPrediction.FallbackReason.UNKNOWN_MOVIE);
        }
        List<ItemNeighbour> pool= neighbours.neighbours(movieId);
        if (pool.isEmpty()) {
            return fallback(userId, movieId, movieMean, ItemBasedPrediction.FallbackReason.NO_ELIGIBLE_NEIGHBOURS);
        }
        List<ItemBasedPrediction.Contribution> contributions= new ArrayList<>();
        double weightedDeviation= 0;
        double totalWeight= 0;
        for (ItemNeighbour neighbour : pool) {
            Double stars= ratings.get(neighbour.neighbourId());
            if (stars == null) {
                continue;
            }
            double mean= training.movieMean(neighbour.neighbourId()).orElseThrow();
            var contribution= new ItemBasedPrediction.Contribution(neighbour.neighbourId(), neighbour.overlap(),
                    neighbour.similarity(), stars, mean);
            contributions.add(contribution);
            weightedDeviation += contribution.weightedDeviation();
            totalWeight += neighbour.similarity();
            if (contributions.size() == maxNeighbours) {
                break;
            }
        }
        if (totalWeight == 0) {
            return fallback(userId, movieId, movieMean, ItemBasedPrediction.FallbackReason.NO_RATING_SUPPORT);
        }
        double prediction= movieMean.orElseThrow() + weightedDeviation / totalWeight;
        return new ItemBasedPrediction(userId, movieId, training.revision(), movieMean,
                OptionalDouble.of(Math.clamp(prediction, 1.0, 5.0)), OptionalDouble.of(prediction),
                contributions, ItemBasedPrediction.FallbackReason.NONE);
    }

    public List<ScoredMovie> recommend(int userId, Collection<Integer> candidateMovieIds, int limit) {
        return recommendWithExplanations(userId, candidateMovieIds, limit).stream()
                .map(result -> new ScoredMovie(result.movieId(), result.predictedRating().orElseThrow()))
                .toList();
    }

    public List<ItemBasedPrediction> recommendWithExplanations(
            int userId, Collection<Integer> candidateMovieIds, int limit) {
        Objects.requireNonNull(candidateMovieIds, "Candidates must not be null");
        if (userId <= 0 || limit < 0) {
            throw new IllegalArgumentException("User ID must be positive and limit nonnegative");
        }
        Set<Integer> candidates= new TreeSet<>();
        for (Integer movieId : candidateMovieIds) {
            if (movieId == null || movieId <= 0) {
                throw new IllegalArgumentException("Candidate movie IDs must be positive");
            }
            candidates.add(movieId);
        }
        if (limit == 0 || training.globalMean().isEmpty()) {
            return List.of();
        }
        candidates.removeAll(training.ratingsByUser(userId).keySet());
        return candidates.stream()
                .map(movieId -> predictWithExplanation(userId, movieId))
                .sorted(Comparator.comparingDouble((ItemBasedPrediction result) ->
                                result.predictedRating().orElseThrow()).reversed()
                        .thenComparingInt(ItemBasedPrediction::movieId))
                .limit(limit)
                .toList();
    }

    private ItemBasedPrediction fallback(int userId, int movieId, OptionalDouble movieMean,
                                         ItemBasedPrediction.FallbackReason reason) {
        return new ItemBasedPrediction(userId, movieId, training.revision(), movieMean,
                baseline.predict(movieId), OptionalDouble.empty(), List.of(), reason);
    }
}
