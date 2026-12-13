package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.recommendation.ItemSimilarityBuilder;
import com.movierecommender.recommendation.ItemSimilarityCache;
import com.movierecommender.recommendation.ItemSimilarityConfig;

import java.util.EnumMap;
import java.util.Objects;
import java.util.concurrent.CancellationException;

// Cache: reuse similarities while ratings and settings match.
public final class ItemSimilarityStore {
    private RatingSnapshot training;
    private final EnumMap<ItemSimilarityConfig.Metric, ItemSimilarityCache> caches=
            new EnumMap<>(ItemSimilarityConfig.Metric.class);

    public synchronized ItemSimilarityCache getOrBuild(RatingSnapshot snapshot, ItemSimilarityConfig config) {
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(config);
        checkInterrupted();
        boolean sameRatings= training != null && training.revision() == snapshot.revision()
                && training.ratings().equals(snapshot.ratings());
        ItemSimilarityCache cached= caches.get(config.metric());
        if (sameRatings && cached != null && cached.config().equals(config)) {
            return cached;
        }

        var built= new ItemSimilarityBuilder(snapshot, config).build();
        checkInterrupted();
        if (!sameRatings) {
            caches.clear();
            training= snapshot;
        }
        // Keep only the latest settings for each similarity method.
        caches.put(config.metric(), built);
        return built;
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Item similarity building was interrupted");
        }
    }
}
