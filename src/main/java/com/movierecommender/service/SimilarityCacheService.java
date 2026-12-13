package com.movierecommender.service;

import com.movierecommender.dao.SimilarityCacheRepository;
import com.movierecommender.dao.SimilarityCacheRepository.Neighbour;
import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.data.RatingSnapshotLoader;

import java.util.List;
import java.util.function.Function;

public final class SimilarityCacheService {

    private final SimilarityCacheRepository cache;
    private final RatingSnapshotLoader snapshots;
    private final String metric;
    private final String fingerprint;
    private final int threshold;
    private final Function<RatingSnapshot, List<Neighbour>> builder;

    public SimilarityCacheService(SimilarityCacheRepository cache, RatingSnapshotLoader snapshots, String metric,
                                  String fingerprint, int threshold, Function<RatingSnapshot, List<Neighbour>> builder) {
        this.cache = cache;
        this.snapshots = snapshots;
        this.metric = metric;
        this.fingerprint = fingerprint;
        this.threshold = threshold;
        this.builder = builder;
    }

    public synchronized boolean refreshIfNeeded() {
        boolean missing = cache.activeRevision(metric, fingerprint).isEmpty();
        if (!missing && cache.changesSinceCache() < threshold) {
            return false;
        }
        refresh();
        return true;
    }

    public synchronized void refresh() {
        RatingSnapshot snapshot = snapshots.load();
        cache.replaceActive(metric, fingerprint, snapshot.revision(), builder.apply(snapshot));
    }
}
