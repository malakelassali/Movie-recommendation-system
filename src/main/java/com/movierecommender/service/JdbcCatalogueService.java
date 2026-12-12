package com.movierecommender.service;

import com.movierecommender.dao.Database;
import com.movierecommender.dao.MovieRepository;
import com.movierecommender.domain.Movie;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class JdbcCatalogueService implements CatalogueService {
    private final Database database;
    private final MovieRepository movies;

    public JdbcCatalogueService(Database database, MovieRepository movies) {
        this.database = Objects.requireNonNull(database);
        this.movies = Objects.requireNonNull(movies);
    }

    @Override
    public List<Movie> search(String titleQuery, String genre, int offset, int limit) {
        if (offset < 0 || limit <= 0) {
            throw new IllegalArgumentException("Offset must be nonnegative and limit positive");
        }

        String filter = Objects.requireNonNull(genre).strip();
        Set<Integer> genres = Set.of();
        if (!filter.isEmpty()) {
            var match = loadGenres().entrySet().stream()
                    .filter(entry -> filter.equalsIgnoreCase(entry.getKey()))
                    .findFirst();
            if (match.isEmpty()) {
                return List.of();
            }
            genres = Set.of(match.orElseThrow().getValue());
        }

        int page = offset / limit;
        int skip = offset % limit;
        var first = movies.search(titleQuery, genres, page, limit);
        if (skip == 0) {
            return first.items();
        }

        // Discover requests one extra result to decide whether Next is available.
        var result = new ArrayList<>(first.items().stream().skip(skip).toList());
        if ((long) (page + 1) * limit < first.totalItems()) {
            var next = movies.search(titleQuery, genres, page + 1, limit);
            result.addAll(next.items().stream().limit(limit - result.size()).toList());
        }
        return List.copyOf(result);
    }

    @Override
    public List<String> genres() {
        return List.copyOf(loadGenres().keySet());
    }

    private LinkedHashMap<String, Integer> loadGenres() {
        return database.read("load catalogue genres", connection -> {
            var genres = new LinkedHashMap<String, Integer>();
            try (var statement = connection.prepareStatement(
                    "SELECT genre_id, name FROM genres ORDER BY name, genre_id");
                 var rows = statement.executeQuery()) {
                while (rows.next()) {
                    genres.put(rows.getString("name"), rows.getInt("genre_id"));
                }
            }
            return genres;
        });
    }
}
