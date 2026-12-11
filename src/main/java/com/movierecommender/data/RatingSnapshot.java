package com.movierecommender.data;

import com.movierecommender.domain.Rating;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;

/**
 * Immutable sparse ratings indexed in both directions. JDBC loaders can supply
 * observed ratings without exposing database connections to recommendation code.
 * During evaluation, construct this from training ratings only.
 */
public final class RatingSnapshot {
    private final long revision;
    private final List<Rating> ratings;
    private final Map<Integer, Map<Integer, Double>> byUser;
    private final Map<Integer, Map<Integer, Double>> byMovie;
    private final OptionalDouble globalMean;
    private final Map<Integer, Double> userMeans;
    private final Map<Integer, Double> movieMeans;

    private RatingSnapshot(long revision, Collection<Rating> observations) {
        if (revision < 0) {
            throw new IllegalArgumentException("Revision must be nonnegative");
        }
        this.revision = revision;
        this.ratings = Objects.requireNonNull(observations).stream()
                .map(Objects::requireNonNull)
                .sorted(Comparator.comparingInt(Rating::userId).thenComparingInt(Rating::movieId))
                .toList();
        Map<Integer, Map<Integer, Double>> users = new TreeMap<>();
        Map<Integer, Map<Integer, Double>> movies = new TreeMap<>();
        for (Rating rating : ratings) {
            Map<Integer, Double> user = users.computeIfAbsent(rating.userId(), key -> new TreeMap<>());
            if (user.putIfAbsent(rating.movieId(), (double) rating.stars()) != null) {
                throw new IllegalArgumentException("Duplicate rating for user " + rating.userId()
                        + " and movie " + rating.movieId());
            }
            movies.computeIfAbsent(rating.movieId(), key -> new TreeMap<>())
                    .put(rating.userId(), (double) rating.stars());
        }
        byUser = freeze(users);
        byMovie = freeze(movies);
        globalMean= ratings.stream().mapToInt(Rating::stars).average();
        userMeans= calculateMeans(byUser);
        movieMeans= calculateMeans(byMovie);
    }

    // Static factory: create a validated snapshot.
    public static RatingSnapshot from(long revision, Collection<Rating> observations) {
        return new RatingSnapshot(revision, observations);
    }

    public long revision() {
        return revision;
    }

    public List<Rating> ratings() {
        return ratings;
    }

    public Map<Integer, Double> ratingsByUser(int userId) {
        return byUser.getOrDefault(userId, Map.of());
    }

    public Map<Integer, Double> ratingsByMovie(int movieId) {
        return byMovie.getOrDefault(movieId, Map.of());
    }

    /** Empty when the snapshot has no observed ratings. */
    public OptionalDouble globalMean() {
        return globalMean;
    }

    public OptionalDouble userMean(int userId) {
        Double mean= userMeans.get(userId);
        return mean == null ? OptionalDouble.empty() : OptionalDouble.of(mean);
    }

    public OptionalDouble movieMean(int movieId) {
        Double mean= movieMeans.get(movieId);
        return mean == null ? OptionalDouble.empty() : OptionalDouble.of(mean);
    }

    public int userRatingCount(int userId) {
        return ratingsByUser(userId).size();
    }

    public int movieRatingCount(int movieId) {
        return ratingsByMovie(movieId).size();
    }

    public Set<Integer> userIds() {
        return byUser.keySet();
    }

    public Set<Integer> movieIds() {
        return byMovie.keySet();
    }

    private static Map<Integer, Double> calculateMeans(Map<Integer, Map<Integer, Double>> index) {
        Map<Integer, Double> means= new TreeMap<>();
        index.forEach((id, vector) -> means.put(id,
                vector.values().stream().mapToDouble(Double::doubleValue).average().orElseThrow()));
        return Collections.unmodifiableMap(means);
    }

    private static Map<Integer, Map<Integer, Double>> freeze(Map<Integer, Map<Integer, Double>> source) {
        Map<Integer, Map<Integer, Double>> result = new TreeMap<>();
        source.forEach((id, vector) -> result.put(id,
                Collections.unmodifiableMap(new TreeMap<>(vector))));
        return Collections.unmodifiableMap(result);
    }
}
