package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.TreeMap;

public final class ItemSimilarityBuilder implements ItemNeighbourSource {
    private final RatingSnapshot training;
    private final ItemSimilarityConfig config;

    public ItemSimilarityBuilder(RatingSnapshot training, ItemSimilarityConfig config) {
        this.training= Objects.requireNonNull(training, "Training snapshot must not be null");
        this.config= Objects.requireNonNull(config, "Configuration must not be null");
    }

    @Override
    public long snapshotRevision() {
        return training.revision();
    }

    @Override
    public ItemSimilarityConfig config() {
        return config;
    }

    @Override
    public List<ItemNeighbour> neighbours(int movieId) {
        if (movieId <= 0) {
            throw new IllegalArgumentException("Movie ID must be positive");
        }
        if (training.movieRatingCount(movieId) < config.minOverlap()) {
            return List.of();
        }
        PriorityQueue<ItemNeighbour> pool= new PriorityQueue<>(ItemNeighbour.ORDER.reversed());
        for (int otherId : training.movieIds()) {
            if (otherId == movieId) {
                continue;
            }
            ItemNeighbour neighbour= compare(movieId, otherId);
            if (neighbour != null) {
                add(pool, neighbour);
            }
        }
        return pool.stream().sorted(ItemNeighbour.ORDER).toList();
    }

    public ItemSimilarityCache build() {
        List<Integer> movieIds= List.copyOf(training.movieIds());
        Map<Integer, PriorityQueue<ItemNeighbour>> pools= new TreeMap<>();
        for (int movieId : movieIds) {
            pools.put(movieId, new PriorityQueue<>(ItemNeighbour.ORDER.reversed()));
        }
        for (int left= 0; left < movieIds.size(); left++) {
            for (int right= left + 1; right < movieIds.size(); right++) {
                ItemNeighbour neighbour= compare(movieIds.get(left), movieIds.get(right));
                if (neighbour != null) {
                    add(pools.get(neighbour.movieId()), neighbour);
                    add(pools.get(neighbour.neighbourId()), new ItemNeighbour(neighbour.neighbourId(),
                            neighbour.movieId(), neighbour.similarity(), neighbour.overlap()));
                }
            }
        }
        List<ItemNeighbour> rows= pools.values().stream().flatMap(pool -> pool.stream()).toList();
        return new ItemSimilarityCache(training.revision(), config, rows);
    }

    private ItemNeighbour compare(int movieId, int otherId) {
        Map<Integer, Double> target= training.ratingsByMovie(movieId);
        Map<Integer, Double> other= training.ratingsByMovie(otherId);
        if (Math.min(target.size(), other.size()) < config.minOverlap()) {
            return null;
        }
        Map<Integer, Double> smaller= target.size() <= other.size() ? target : other;
        Map<Integer, Double> larger= target.size() <= other.size() ? other : target;
        int overlap= 0;
        for (int userId : smaller.keySet()) {
            if (larger.containsKey(userId)) {
                overlap++;
            }
        }
        if (overlap < config.minOverlap()) {
            return null;
        }
        double weight= config.metric().calculate(target, other);
        return Double.isFinite(weight) && weight > 0
                ? new ItemNeighbour(movieId, otherId, weight, overlap) : null;
    }

    private void add(PriorityQueue<ItemNeighbour> pool, ItemNeighbour neighbour) {
        pool.add(neighbour);
        if (pool.size() > config.neighbourPoolSize()) {
            pool.remove();
        }
    }
}
