package com.movierecommender.recommendation;

import java.util.List;

/** Finds similar movies, sorted by similarity and then movie ID. */
public interface ItemNeighbourSource {
    long snapshotRevision();

    ItemSimilarityConfig config();

    List<ItemNeighbour> neighbours(int movieId);
}
