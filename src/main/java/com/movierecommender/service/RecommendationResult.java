package com.movierecommender.service;

import java.util.List;

public record RecommendationResult(int userId, String method, long ratingsRevision,
                                   List<RecommendationItem> items) {
    public RecommendationResult {
        items = List.copyOf(items);
    }
}
