package com.movierecommender.service;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.dao.RatingRepository;
import com.movierecommender.dao.UserRepository;
import com.movierecommender.domain.Rating;
import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.data.RatingSnapshotLoader;
import com.movierecommender.domain.User;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Development implementation. Data exists for one application session. */
// Repository: store profiles and ratings in memory.
public final class InMemoryProfileRepository
        implements UserRepository, RatingRepository, RatingSnapshotLoader {

    private final Map<Integer, User> users = new LinkedHashMap<>();

    private final Map<Integer, Map<Integer, Integer>> ratings =
            new LinkedHashMap<>();

    private int nextUserId = 1;
    private long revision;

    @Override
    public synchronized User create(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Enter a profile name.");
        }

        var user = new User(nextUserId++, displayName.strip());
        users.put(user.id(), user);

        return user;
    }

    @Override
    public synchronized List<User> findAll() {
        return users.values().stream()
                .sorted(
                        Comparator.comparing(
                                User::displayName,
                                String.CASE_INSENSITIVE_ORDER
                        ).thenComparingInt(User::id)
                )
                .toList();
    }

    @Override
    public synchronized Optional<User> findById(int userId) {
        return Optional.ofNullable(users.get(userId));
    }

    @Override
    public synchronized Optional<Integer> find(
            int userId,
            int movieId
    ) {
        return Optional.ofNullable(
                ratings.getOrDefault(userId, Map.of()).get(movieId)
        );
    }

    @Override
    public synchronized int countForUser(int userId) {
        return ratings.getOrDefault(userId, Map.of()).size();
    }

    @Override
    public synchronized RatingChange upsert(
            int userId,
            int movieId,
            int stars
    ) {
        new Rating(userId, movieId, stars);

        if (!users.containsKey(userId)) {
            throw new IllegalArgumentException("Unknown profile");
        }

        Map<Integer, Integer> userRatings = ratings.computeIfAbsent(
                userId,
                id -> new LinkedHashMap<>()
        );

        userRatings.put(movieId, stars);
        revision++;

        return new RatingChange(
                userId,
                movieId,
                stars,
                revision,
                userRatings.size()
        );
    }
    @Override
    public synchronized RatingSnapshot load() {
        var observations = new java.util.ArrayList<Rating>();
        ratings.forEach((userId, userRatings) ->
                userRatings.forEach((movieId, stars) ->
                        observations.add(new Rating(userId, movieId, stars))));
        return RatingSnapshot.from(revision, observations);
    }
}