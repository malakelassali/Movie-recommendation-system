package com.movierecommender.dao;

import java.util.Optional;
import java.util.OptionalInt;

public interface MovieMetadataRepository {

    Optional<MovieMetadata> find(int movieId);

    void save(int movieId, int tmdbId, String posterUrl);

    record MovieMetadata(int movieId, OptionalInt tmdbId, Optional<String> posterUrl) {
    }
}
