package com.movierecommender.dao;

import com.movierecommender.domain.Genre;

import java.util.List;

public interface GenreRepository {
    List<Genre> findAll();
}
