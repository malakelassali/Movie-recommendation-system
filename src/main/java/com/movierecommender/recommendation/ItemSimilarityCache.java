package com.movierecommender.recommendation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** Keeps movie similarities so we don't have to calculate them again. */
public final class ItemSimilarityCache implements ItemNeighbourSource {
    private final long snapshotRevision;
    private final ItemSimilarityConfig config;
    private final Map<Integer, List<ItemNeighbour>> byMovie;
    private final List<ItemNeighbour> rows;

    public ItemSimilarityCache(long snapshotRevision, ItemSimilarityConfig config,
                               Collection<ItemNeighbour> rows) {
        if (snapshotRevision < 0) {
            throw new IllegalArgumentException("Snapshot revision must be nonnegative");
        }
        this.snapshotRevision= snapshotRevision;
        this.config= Objects.requireNonNull(config, "Configuration must not be null");
        Objects.requireNonNull(rows, "Neighbour rows must not be null");
        Map<Integer, List<ItemNeighbour>> grouped= new TreeMap<>();
        Map<Integer, Set<Integer>> seen= new TreeMap<>();
        for (ItemNeighbour row : rows) {
            Objects.requireNonNull(row, "Neighbour row must not be null");
            if (row.overlap() < config.minOverlap()) {
                throw new IllegalArgumentException("Neighbour overlap is below the configured minimum");
            }
            if (!seen.computeIfAbsent(row.movieId(), key -> new HashSet<>()).add(row.neighbourId())) {
                throw new IllegalArgumentException("Duplicate neighbour for movie " + row.movieId());
            }
            List<ItemNeighbour> pool= grouped.computeIfAbsent(row.movieId(), key -> new ArrayList<>());
            pool.add(row);
            if (pool.size() > config.neighbourPoolSize()) {
                throw new IllegalArgumentException("Neighbour rows exceed the configured pool size");
            }
        }
        grouped.replaceAll((movieId, pool) -> pool.stream().sorted(ItemNeighbour.ORDER).toList());
        byMovie= Collections.unmodifiableMap(grouped);
        this.rows= byMovie.values().stream().flatMap(Collection::stream).toList();
    }

    @Override
    public long snapshotRevision() {
        return snapshotRevision;
    }

    @Override
    public ItemSimilarityConfig config() {
        return config;
    }

    public List<ItemNeighbour> rows() {
        return rows;
    }

    @Override
    public List<ItemNeighbour> neighbours(int movieId) {
        if (movieId <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }
        return byMovie.getOrDefault(movieId, List.of());
    }
}
