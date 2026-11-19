package com.movierecommender.dao;

import com.movierecommender.domain.User;
import java.util.List;
import java.util.Optional;

public interface UserRepository {
    User create(String displayName);

    List<User> findAll();

    Optional<User> findById(int userId);
}
