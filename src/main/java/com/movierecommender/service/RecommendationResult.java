package com.movierecommender.service;

import java.util.List;

public record RecommendationResult(int userId, String method, long ratingsRevision,
                                   long latestRatingsRevision, List<RecommendationItem> items) {
    public RecommendationResult {
        if (userId <= 0 || method == null || method.isBlank() || ratingsRevision < 0 || latestRatingsRevision < 0) {
            throw new IllegalArgumentException("Result metadata must be valid");
        }
        items = List.copyOf(items);
        for (var item : items) {
            item.explanation().evidence().ifPresent(evidence -> {
                if (evidence.userId() != userId || !evidence.method().equals(method)) {
                    throw new IllegalArgumentException("Scoring evidence must match the requested user and method");
                }
            });
        }
    }

    public RecommendationResult(int userId, String method, long ratingsRevision, List<RecommendationItem> items) {
        this(userId, method, ratingsRevision, ratingsRevision, items);
    }

    public boolean isStale() {
        return ratingsRevision != latestRatingsRevision || items.stream().anyMatch(this::isStale);
    }

    public boolean isStale(RecommendationItem item) {
        return item.explanation().evidence().map(evidence -> evidence.isStale(latestRatingsRevision))
                .orElse(ratingsRevision != latestRatingsRevision);
    }
}
