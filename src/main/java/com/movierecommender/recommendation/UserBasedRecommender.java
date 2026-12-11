package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.recommendation.similarity.Similarity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;

/** Uses positively similar users, adjusting their ratings around each user's average. */
public final class UserBasedRecommender {
    private final RatingSnapshot training;
    private final Similarity similarity;
    private final int maxNeighbours;
    private final int minOverlap;
    private final PopularityBaseline baseline;

    // Dependency injection: receive the similarity rule.
    public UserBasedRecommender(RatingSnapshot training, Similarity similarity,
                                int maxNeighbours, int minOverlap, double smoothing) {
        this.training= Objects.requireNonNull(training, "Training snapshot must not be null");
        this.similarity= Objects.requireNonNull(similarity, "Similarity must not be null");
        if (maxNeighbours <= 0 || minOverlap <= 0) {
            throw new IllegalArgumentException("Neighbour limit and minimum overlap must be positive");
        }
        this.maxNeighbours= maxNeighbours;
        this.minOverlap = minOverlap;
        baseline= new PopularityBaseline(training, smoothing);
    }

    public OptionalDouble predict(int userId, int movieId) {
        return predictWithExplanation(userId, movieId).predictedRating();
    }

    /** Calculates a score and keeps the numbers used so we can explain it. */
    public UserBasedPrediction predictWithExplanation(int userId, int movieId) {
        if (userId <= 0 || movieId <= 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive");
        }
        return predict(userId, movieId, training.userMean(userId), neighbours(userId));
    }

    public List<ScoredMovie> recommend(int userId, Collection<Integer> candidateMovieIds, int limit) {
        return recommendWithExplanations(userId, candidateMovieIds, limit).stream()
                .map(result -> new ScoredMovie(result.movieId(), result.predictedRating().orElseThrow()))
                .toList();
    }

    /** Returns the recommended movies in score order, with the calculation for each one. */
    public List<UserBasedPrediction> recommendWithExplanations(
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
        if (limit == 0 || candidates.isEmpty() || training.globalMean().isEmpty()) {
            return List.of();
        }

        Set<Integer> rated= training.ratingsByUser(userId).keySet();
        candidates.removeAll(rated);
        if (candidates.isEmpty()) {
            return List.of();
        }
        OptionalDouble userMean= training.userMean(userId);
        List<Neighbour> neighbours= neighbours(userId);
        return candidates.stream()
                .map(movieId -> predict(userId, movieId, userMean, neighbours))
                .sorted(Comparator.comparingDouble((UserBasedPrediction result) ->
                                result.predictedRating().orElseThrow()).reversed()
                        .thenComparingInt(UserBasedPrediction::movieId))
                .limit(limit)
                .toList();
    }

    private List<Neighbour> neighbours(int userId) {
        Map<Integer, Double> target= training.ratingsByUser(userId);
        if (target.size()<minOverlap) {
            return List.of();
        }
        List<Neighbour> result= new ArrayList<>();
        for (int otherId : training.userIds()) {
            if (otherId==userId) {
                continue;
            }
            Map<Integer, Double> other= training.ratingsByUser(otherId);
            int overlap= 0;
            for (int movieId : target.keySet()) {
                if (other.containsKey(movieId)) {
                    overlap++;
                }
            }
            if (overlap < minOverlap) {
                continue;
            }
            double weight= similarity.calculate(target, other);
            if (Double.isFinite(weight) && weight > 0) {
                result.add(new Neighbour(otherId, weight, overlap));
            }
        }
        result.sort(Comparator.comparingDouble(Neighbour::weight).reversed()
                .thenComparingInt(Neighbour::userId));
        return result;
    }

    private UserBasedPrediction predict(int userId, int movieId, OptionalDouble userMean,
                                        List<Neighbour> neighbours) {
        Map<Integer, Double> ratings= training.ratingsByMovie(movieId);
        List<UserBasedPrediction.Contribution> contributions = new ArrayList<>();
        double weightedDeviation= 0;
        double totalWeight= 0;
        for (Neighbour neighbour : neighbours) {
            Double stars= ratings.get(neighbour.userId());
            if (stars == null) {
                continue;
            }
            // Similarity uses shared movies; this mean uses the neighbour's whole training history.
            double mean= training.userMean(neighbour.userId()).orElseThrow();
            UserBasedPrediction.Contribution contribution = new UserBasedPrediction.Contribution(
                    neighbour.userId(), neighbour.overlap(), neighbour.weight(), stars, mean);
            contributions.add(contribution);
            weightedDeviation += contribution.weightedDeviation();
            totalWeight += neighbour.weight();
            if (contributions.size() == maxNeighbours) {
                break;
            }
        }
        if (totalWeight==0) {
            return new UserBasedPrediction(userId, movieId, training.revision(), userMean,
                    baseline.predict(movieId), OptionalDouble.empty(), contributions,
                    fallbackReason(userId, userMean, neighbours));
        }
        double prediction= userMean.orElseThrow() + weightedDeviation/totalWeight;
        return new UserBasedPrediction(userId, movieId, training.revision(), userMean,
                OptionalDouble.of(Math.clamp(prediction, 1.0, 5.0)), OptionalDouble.of(prediction),
                contributions, UserBasedPrediction.FallbackReason.NONE);
    }

    private UserBasedPrediction.FallbackReason fallbackReason(
            int userId, OptionalDouble userMean, List<Neighbour> neighbours) {
        if (training.globalMean().isEmpty()) {
            return UserBasedPrediction.FallbackReason.NO_TRAINING_RATINGS;
        }
        if (userMean.isEmpty()) {
            return UserBasedPrediction.FallbackReason.UNKNOWN_USER;
        }
        if (training.userRatingCount(userId) < minOverlap) {
            return UserBasedPrediction.FallbackReason.INSUFFICIENT_HISTORY;
        }
        if (neighbours.isEmpty()) {
            return UserBasedPrediction.FallbackReason.NO_ELIGIBLE_NEIGHBOURS;
        }
        return UserBasedPrediction.FallbackReason.NO_RATING_SUPPORT;
    }

    private record Neighbour(int userId, double weight, int overlap) {
    }
}
