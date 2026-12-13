package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.ItemSimilarityBuilder;
import com.movierecommender.recommendation.ItemSimilarityCache;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TinyMovieFixture;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ItemSimilarityStoreTest {
    private final RatingSnapshot training = TinyMovieFixture.training();
    private final ItemSimilarityConfig cosine = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
    private final ItemSimilarityConfig pearson = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2);

    @Test
    void reusesBothMethodsForEquivalentSnapshots() {
        var store = new ItemSimilarityStore();
        var first = store.getOrBuild(training, cosine);
        var second = store.getOrBuild(training, pearson);
        var equivalent = RatingSnapshot.from(training.revision(), training.ratings().reversed());
        assertSame(first, store.getOrBuild(equivalent, cosine));
        assertSame(second, store.getOrBuild(equivalent, pearson));
        assertEquals(new ItemSimilarityBuilder(training, cosine).build().rows(), first.rows());
        assertEquals(new ItemSimilarityBuilder(training, pearson).build().rows(), second.rows());
    }

    @Test
    void newRevisionInvalidatesBothMethods() {
        var store = new ItemSimilarityStore();
        var beforeCosine = store.getOrBuild(training, cosine);
        var beforePearson = store.getOrBuild(training, pearson);
        var latest = RatingSnapshot.from(2, training.ratings());
        var afterCosine = store.getOrBuild(latest, cosine);
        var afterPearson = store.getOrBuild(latest, pearson);
        assertNotSame(beforeCosine, afterCosine);
        assertNotSame(beforePearson, afterPearson);
        assertEquals(2, afterCosine.snapshotRevision());
        assertEquals(2, afterPearson.snapshotRevision());
        assertSame(afterCosine, store.getOrBuild(latest, cosine));
        assertSame(afterPearson, store.getOrBuild(latest, pearson));
    }

    @Test
    void changedRatingsCannotReuseACacheWithTheSameRevision() {
        var store = new ItemSimilarityStore();
        var before = store.getOrBuild(training, cosine);
        var ratings = new ArrayList<>(training.ratings());
        ratings.set(0, new Rating(1, 10, 1));
        var latest = RatingSnapshot.from(training.revision(), ratings);
        var after = store.getOrBuild(latest, cosine);
        assertNotSame(before, after);
        assertNotEquals(before.rows(), after.rows());
        assertEquals(new ItemSimilarityBuilder(latest, cosine).build().rows(), after.rows());
    }

    @Test
    void changedPoolSizeOrOverlapRebuildsOnlyThatMethod() {
        var store = new ItemSimilarityStore();
        var first = store.getOrBuild(training, cosine);
        var otherMethod = store.getOrBuild(training, pearson);
        var smallerPool = new ItemSimilarityConfig(cosine.metric(), 2, 2);
        var second = store.getOrBuild(training, smallerPool);
        assertNotSame(first, second);
        assertTrue(second.rows().stream().allMatch(row -> second.neighbours(row.movieId()).size() <= 2));
        var moreOverlap = new ItemSimilarityConfig(cosine.metric(), 2, 3);
        var third = store.getOrBuild(training, moreOverlap);
        assertNotSame(second, third);
        assertEquals(moreOverlap, third.config());
        assertEquals(new ItemSimilarityBuilder(training, moreOverlap).build().rows(), third.rows());
        assertSame(otherMethod, store.getOrBuild(training, pearson));
    }

    @Test
    void concurrentRequestsShareOneCompletedCache() throws Exception {
        var store = new ItemSimilarityStore();
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(4)) {
            var requests = new ArrayList<Future<ItemSimilarityCache>>();
            for (int i = 0; i < 4; i++) {
                requests.add(workers.submit(() -> {
                    start.await();
                    return store.getOrBuild(training, cosine);
                }));
            }
            start.countDown();
            var first = requests.getFirst().get(5, TimeUnit.SECONDS);
            for (var request : requests) {
                assertSame(first, request.get(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void interruptedRequestsLeaveTheCompletedCacheAvailable() {
        var store = new ItemSimilarityStore();
        var previous = store.getOrBuild(training, cosine);
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class,
                    () -> store.getOrBuild(RatingSnapshot.from(2, List.of()), cosine));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        assertSame(previous, store.getOrBuild(training, cosine));
    }
}
