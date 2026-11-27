package com.movierecommender.recommendation;

import java.util.Comparator;

/** Stores how similar two movies are and how many users rated both. */
public record ItemNeighbour(int movieId, int neighbourId, double similarity, int overlap) {
    static final Comparator<ItemNeighbour> ORDER= Comparator.comparingDouble(ItemNeighbour::similarity)
            .reversed().thenComparingInt(ItemNeighbour::neighbourId);

    public ItemNeighbour {
        if (movieId <= 0 || neighbourId <= 0 || movieId == neighbourId) {
            throw new IllegalArgumentException("Movie IDs must be positive and distinct");
        }
        if (!Double.isFinite(similarity) || similarity <= 0 || similarity > 1) {
            throw new IllegalArgumentException("Similarity must be finite, positive and at most one");
        }
        if (overlap <= 0) {
            throw new IllegalArgumentException("Overlap must be positive");
        }
    }
}
