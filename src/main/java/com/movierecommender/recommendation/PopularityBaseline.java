package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;

/** A movie-average baseline using only the supplied training snapshot. */
public final class PopularityBaseline {
    private final RatingSnapshot training;
    private final double smoothing;

    /** smoothing is the weight of the global-mean prior; zero disables shrinkage. */
    public PopularityBaseline(RatingSnapshot training, double smoothing) {
        this.training= Objects.requireNonNull(training, "Training snapshot must not be null");
        if (!Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Smoothing must be finite and nonnegative");
        }
        this.smoothing= smoothing;
    }

    /** No training ratings means no prediction; unrated movies use the global mean. */
    public OptionalDouble predict(int movieId) {
        if (movieId <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }
        OptionalDouble global= training.globalMean();
        if (global.isEmpty() || training.movieRatingCount(movieId) == 0) {
            return global;
        }
        int count= training.movieRatingCount(movieId);
        double weight= count / (count + smoothing);
        double score= weight * training.movieMean(movieId).orElseThrow()
                + (1 - weight) * global.orElseThrow();
        return OptionalDouble.of(Math.clamp(score, 1.0, 5.0));
    }

    /**
     * Rank the explicit catalogue candidates by score, then ascending movie ID.
     * Scores are not personalized; only exclusion of already-rated movies is user-specific.
     * Candidate IDs may include movies without training ratings and are deduplicated.
     */
    public List<ScoredMovie> recommend(int userId, Collection<Integer> candidateMovieIds, int limit) {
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
        Set<Integer> rated= training.ratingsByUser(userId).keySet();
        return candidates.stream()
                .filter(movieId -> !rated.contains(movieId))
                .map(movieId -> new ScoredMovie(movieId, predict(movieId).orElseThrow()))
                .sorted(Comparator.comparingDouble(ScoredMovie::predictedRating).reversed()
                        .thenComparingInt(ScoredMovie::movieId))
                .limit(limit)
                .toList();
    }
}
