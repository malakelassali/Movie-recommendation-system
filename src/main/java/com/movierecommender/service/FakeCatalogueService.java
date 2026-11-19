package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalInt;

/** Small, deterministic catalogue for developing the desktop application. */
public final class FakeCatalogueService implements CatalogueService {
    private final List<Movie> movies = List.of(
            new Movie(1, "Toy Story", OptionalInt.of(1995), List.of("Animation", "Comedy")),
            new Movie(2, "GoldenEye", OptionalInt.of(1995), List.of("Action", "Thriller")),
            new Movie(3, "Four Rooms", OptionalInt.of(1995), List.of("Comedy")),
            new Movie(4, "Get Shorty", OptionalInt.of(1995), List.of("Action", "Comedy")),
            new Movie(5, "Copycat", OptionalInt.of(1995), List.of("Crime", "Thriller")),
            new Movie(6, "Shanghai Triad", OptionalInt.of(1995), List.of("Crime", "Drama")),
            new Movie(7, "Twelve Monkeys", OptionalInt.of(1995), List.of("Drama", "Sci-Fi")),
            new Movie(8, "Babe", OptionalInt.of(1995), List.of("Children", "Comedy")),
            new Movie(9, "Dead Man Walking", OptionalInt.of(1995), List.of("Drama")),
            new Movie(10, "Richard III", OptionalInt.of(1995), List.of("Drama", "War")),
            new Movie(11, "Seven", OptionalInt.of(1995), List.of("Crime", "Thriller")),
            new Movie(12, "The Usual Suspects", OptionalInt.of(1995), List.of("Crime", "Thriller"))
    );

    @Override
    public List<Movie> search(String titleQuery, String genre, int offset, int limit) {
        String query = Objects.requireNonNull(titleQuery).strip().toLowerCase(Locale.ROOT);
        String filter = Objects.requireNonNull(genre).strip();
        if (offset < 0 || limit <= 0) {
            throw new IllegalArgumentException("Offset must be nonnegative and limit positive");
        }
        return movies.stream()
                .filter(movie -> movie.title().toLowerCase(Locale.ROOT).contains(query))
                .filter(movie -> filter.isEmpty()
                        || movie.genres().stream().anyMatch(filter::equalsIgnoreCase))
                .sorted(Comparator.comparing(Movie::title, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingInt(Movie::id))
                .skip(offset)
                .limit(limit)
                .toList();
    }

    @Override
    public List<String> genres() {
        return movies.stream().flatMap(movie -> movie.genres().stream()).distinct().sorted().toList();
    }
}
