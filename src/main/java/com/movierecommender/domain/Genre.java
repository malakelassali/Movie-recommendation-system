package com.movierecommender.domain;

import java.util.Objects;

public record Genre(int id, String name) {
    public Genre {
        if (id < 0) {
            throw new IllegalArgumentException("Genre ID must not be negative");
        }
        name = Objects.requireNonNull(name, "Genre name must not be null").strip();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Genre name must not be blank");
        }
    }
}
