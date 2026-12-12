package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TmdbPosterServiceTest {
    @Test
    void retriesWithYearFromTheTitle() {
        var movie = new Movie(1251, "A Chef in Love (1996)", OptionalInt.of(1997), List.of());
        assertEquals(List.of(
                new TmdbPosterService.Lookup("A Chef in Love", OptionalInt.of(1997)),
                new TmdbPosterService.Lookup("A Chef in Love", OptionalInt.of(1996))
        ), TmdbPosterService.lookupsFor(movie));
    }

    @Test
    void retriesBothTitlesWithTheAvailableYears() {
        var movie = new Movie(1633, "\u00c1 k\u00f6ldum klaka (Cold Fever) (1994)",
                OptionalInt.of(1996), List.of());
        var lookups = TmdbPosterService.lookupsFor(movie);
        assertEquals(6, lookups.size());
        assertEquals(new TmdbPosterService.Lookup("Cold Fever", OptionalInt.of(1994)), lookups.get(2));
        assertEquals(new TmdbPosterService.Lookup("\u00c1 k\u00f6ldum klaka", OptionalInt.of(1996)), lookups.getLast());
    }
}
