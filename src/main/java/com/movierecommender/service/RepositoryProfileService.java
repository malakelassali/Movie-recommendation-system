package com.movierecommender.service;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.dao.RatingRepository;
import com.movierecommender.dao.UserRepository;
import com.movierecommender.domain.Rating;
import com.movierecommender.domain.User;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

// Service layer: apply profile and rating rules.
public final class RepositoryProfileService implements ProfileService {
    private final UserRepository users;
    private final RatingRepository ratings;

    // Dependency injection: receive the repositories.
    public RepositoryProfileService(
            UserRepository users,
            RatingRepository ratings
    ) {
        this.users = Objects.requireNonNull(users);
        this.ratings = Objects.requireNonNull(ratings);
    }

    @Override
    public List<User> profiles() {
        return List.copyOf(users.findAll());
    }

    @Override
    public User createProfile(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Enter a profile name.");
        }

        return users.create(displayName.strip());
    }

    @Override
    public Optional<Integer> rating(int userId, int movieId) {
        requireUser(userId);

        if (movieId <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }

        return ratings.find(userId, movieId);
    }

    @Override
    public int ratingCount(int userId) {
        requireUser(userId);
        return ratings.countForUser(userId);
    }

    @Override
    public RatingChange saveRating(int userId, int movieId, int stars) {
        new Rating(userId, movieId, stars);
        requireUser(userId);

        return ratings.upsert(userId, movieId, stars);
    }

    private void requireUser(int userId) {
        if (users.findById(userId).isEmpty()) {
            throw new IllegalArgumentException(
                    "This profile no longer exists."
            );
        }
    }
}