package com.movierecommender.service;

import java.util.List;

public record RecommendationExplanation(String summary, List<String> facts, boolean fallback) {
    public RecommendationExplanation {
        facts = List.copyOf(facts);
    }
}
