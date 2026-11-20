package com.movierecommender.data;

/** Loads every observed rating plus its revision from one consistent read. */
public interface RatingSnapshotLoader {
    RatingSnapshot load();
}