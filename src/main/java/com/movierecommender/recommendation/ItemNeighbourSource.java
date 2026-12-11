package com.movierecommender.recommendation;

import java.util.List;

/** Finds similar movies, sorted by similarity and then movie ID. */
// Strategy: use calculated or cached neighbours.
public interface ItemNeighbourSource {
    long snapshotRevision();

    ItemSimilarityConfig config();

    List<ItemNeighbour> neighbours(int movieId);
}
