package com.movierecommender.service;

import java.util.List;

public record RecommendationResult(int userId, String method, long ratingsRevision, long modelRevision,
                                   List<RecommendationItem> items) {
    public boolean staleModel() {
        return modelRevision != ratingsRevision;
    }

    public RecommendationResult {
        items = List.copyOf(items);
    }
}
