package com.movierecommender.domain;

/** An observed whole-star rating. Missing ratings have no Rating object. */
public record Rating(int userId, int movieId, int stars) {
    public Rating {
        if (userId <= 0 || movieId <= 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive");
        }
        if (stars < 1 || stars > 5) {
            throw new IllegalArgumentException("Stars must be between 1 and 5");
        }
    }
}
