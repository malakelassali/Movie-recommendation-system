package com.movierecommender.recommendation;

/** Called on the training thread. Application services arrange UI thread delivery. */
// Callback: report each completed epoch.
@FunctionalInterface
public interface TrainingListener {
    void onEpoch(EpochStats stats);
}
