package com.movierecommender.data;

import com.movierecommender.domain.Rating;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    }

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

    private static Map<Integer, Map<Integer, Double>> freeze(Map<Integer, Map<Integer, Double>> source) {
        Map<Integer, Map<Integer, Double>> result = new TreeMap<>();
        source.forEach((id, vector) -> result.put(id,
                Collections.unmodifiableMap(new TreeMap<>(vector))));
        return Collections.unmodifiableMap(result);
    }
}
