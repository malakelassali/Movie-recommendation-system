package com.movierecommender.service;

import java.net.URI;
import java.util.Optional;

public record MovieMedia(
        int tmdbId,
        String overview,
        Optional<URI> posterUrl,
        Optional<URI> backdropUrl
) {
}
