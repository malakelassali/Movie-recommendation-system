package com.movierecommender.service;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.domain.User;
import java.util.List;
import java.util.Optional;

public interface ProfileService {
    List<User> profiles();

    User createProfile(String displayName);

    Optional<Integer> rating(int userId, int movieId);

    int ratingCount(int userId);

    RatingChange saveRating(int userId, int movieId, int stars);
}