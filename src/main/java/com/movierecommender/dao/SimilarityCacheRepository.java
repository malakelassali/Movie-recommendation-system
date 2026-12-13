package com.movierecommender.dao;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

public interface SimilarityCacheRepository {

    void replaceActive(String metric, String fingerprint, long snapshotRevision, List<Neighbour> rows);

    Optional<CachedVersion> loadActive(String metric, String fingerprint);

    OptionalLong activeRevision(String metric, String fingerprint);

    int changesSinceCache();

    record Neighbour(int movieId, int neighbourId, double similarity, int overlap) {
    }

    record CachedVersion(long snapshotRevision, Map<Integer, List<Neighbour>> neighbours) {
    }
}
