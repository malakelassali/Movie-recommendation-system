package com.movierecommender.recommendation;

/** Called on the training thread. Application services arrange UI thread delivery. */
@FunctionalInterface
public interface TrainingListener {
    void onEpoch(EpochStats stats);
}
