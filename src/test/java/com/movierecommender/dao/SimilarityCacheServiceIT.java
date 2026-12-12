package com.movierecommender.dao;

import com.movierecommender.dao.SimilarityCacheRepository.Neighbour;
import com.movierecommender.service.SimilarityCacheService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimilarityCacheServiceIT extends RepositoryTestBase {

    private final AtomicInteger builds = new AtomicInteger();

    private SimilarityCacheService service(int threshold) {
        return new SimilarityCacheService(new JdbcSimilarityCacheRepository(database),
                new JdbcRatingSnapshotLoader(database), "cosine", "k=2", threshold, snapshot -> {
            builds.incrementAndGet();
            return List.of(new Neighbour(1, 2, 0.5, 2));
        });
    }

    @Test
    void buildsWhenThereIsNoCacheAndThenWaitsForEnoughChanges() {
        SimilarityCacheService service = service(2);
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        assertTrue(service.refreshIfNeeded());      // no cache yet
        assertFalse(service.refreshIfNeeded());     // nothing changed
        ratings.upsert(1, 4, 5);
        assertFalse(service.refreshIfNeeded());     // 1 change, threshold is 2
        ratings.upsert(1, 5, 5);
        assertTrue(service.refreshIfNeeded());      // 2 changes
        assertFalse(service.refreshIfNeeded());     // acknowledged
        assertEquals(2, builds.get());
        assertEquals(2, new JdbcSimilarityCacheRepository(database).activeRevision("cosine", "k=2").getAsLong());
    }

    @Test
    void manualRefreshAlwaysBuilds() {
        SimilarityCacheService service = service(100);
        service.refresh();
        service.refresh();

        assertEquals(2, builds.get());
    }
}
