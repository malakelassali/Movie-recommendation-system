package com.movierecommender.dao;

/** Returned after a committed rating save so C can refresh the screen. */
public record RatingChange(int userId, int movieId, int stars, long ratingsRevision, int userRatingCount) { }