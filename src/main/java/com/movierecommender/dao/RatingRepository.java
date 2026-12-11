package com.movierecommender.dao;

import java.util.Optional;

// Repository: read and save ratings through one interface.
public interface RatingRepository {
    /** Inserts or updates one row per (user, movie); bumps the ratings revision in the same transaction. */
    RatingChange upsert(int userId, int movieId, int stars);

    Optional<Integer> find(int userId, int movieId);

    int countForUser(int userId);
}
