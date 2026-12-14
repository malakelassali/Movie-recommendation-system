package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshotLoader;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.PopularityBaseline;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Facade for snapshot loading, strategy selection and current rated-movie exclusion. */
public final class RecommendationService {
    private final CatalogueService catalogue;
    private final RatingSnapshotLoader snapshots;
    private final Map<String, RecommendationStrategy> strategies;

    // Dependency injection: receive services and methods.
    public RecommendationService(CatalogueService catalogue, RatingSnapshotLoader snapshots,
                                 List<RecommendationStrategy> methods) {
        this.catalogue = Objects.requireNonNull(catalogue);
        this.snapshots = Objects.requireNonNull(snapshots);
        var registered = new LinkedHashMap<String, RecommendationStrategy>();
        for (var method : methods) {
            if (method.name() == null || method.name().isBlank()
                    || registered.putIfAbsent(method.name(), method) != null) {
                throw new IllegalArgumentException("Recommendation names must be distinct and nonblank");
            }
        }
        if (registered.isEmpty()) {
            throw new IllegalArgumentException("At least one recommendation method is required");
        }
        strategies = Collections.unmodifiableMap(registered);
    }

    public List<String> availableMethods() {
        return List.copyOf(strategies.keySet());
    }

    public RecommendationResult recommend(int userId, String method, int limit) {
        if (userId <= 0 || limit <= 0) {
            throw new IllegalArgumentException("User ID and recommendation limit must be positive");
        }
        RecommendationStrategy strategy = strategies.get(method);
        if (strategy == null) {
            throw new IllegalArgumentException("This recommendation method is not connected");
        }
        var snapshot = snapshots.load();
        List<Movie> movies = loadCatalogue();
        var candidateIds = new HashSet<Integer>();
        movies.forEach(movie -> candidateIds.add(movie.id()));
        var seen = new HashSet<Integer>();
        var ranking = strategy.rank(snapshot, movies, userId, movies.size());
        // Include saves that finished while scores were being calculated.
        var latest = snapshots.load();
        var items = ranking.items().stream()
                .filter(item -> candidateIds.contains(item.movie().id()))
                .filter(item -> !snapshot.ratingsByUser(userId).containsKey(item.movie().id()))
                .filter(item -> !latest.ratingsByUser(userId).containsKey(item.movie().id()))
                .filter(item -> seen.add(item.movie().id()))
                .limit(limit)
                .toList();
        return new RecommendationResult(userId, method, snapshot.revision(), latest.revision(),
                ranking.modelRevision(), items);
    }

    public List<Movie> topMovies(int limit) {
        var snapshot = snapshots.load();
        var baseline = new PopularityBaseline(snapshot, 10);
        return loadCatalogue().stream()
                .filter(movie -> snapshot.movieRatingCount(movie.id()) > 0)
                .sorted(Comparator.comparingDouble((Movie movie) -> baseline.predict(movie.id()).orElseThrow())
                        .reversed().thenComparingInt(Movie::id))
                .limit(limit)
                .toList();
    }

    private List<Movie> loadCatalogue() {
        var movies = new ArrayList<Movie>();
        int offset = 0;
        int pageSize = 200;
        while (true) {
            List<Movie> page = catalogue.search("", "", offset, pageSize);
            movies.addAll(page);
            if (page.size() < pageSize) {
                return List.copyOf(movies);
            }
            offset += pageSize;
        }
    }
}
