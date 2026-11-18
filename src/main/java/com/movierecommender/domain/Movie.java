package com.movierecommender.domain;

import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/** Catalogue information shared by the repository and the desktop app. */
public record Movie(int id, String title, OptionalInt releaseYear, List<String> genres) {
    public Movie {
        if (id <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }
        title = Objects.requireNonNull(title, "Title must not be null").strip();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Title must not be blank");
        }
        Objects.requireNonNull(releaseYear, "Release year must not be null");
        if (releaseYear.isPresent() && releaseYear.getAsInt() <= 0) {
            throw new IllegalArgumentException("Release year must be positive");
        }
        genres = List.copyOf(genres);
    }
}

