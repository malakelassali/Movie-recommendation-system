package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.TrainingConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MatrixFactorizationModelStoreTest {
    private final TrainingConfig config = new TrainingConfig(2, .02, .01, 3, 42, 2);

    @Test
    void reusesOnlyModelsWithMatchingRatingsAndSettings() {
        var store = new MatrixFactorizationModelStore();
        var snapshot = snapshot(1, 5);
        var first = store.getOrTrain(snapshot, config);
        assertSame(first, store.getOrTrain(snapshot(1, 5), config));
        var changedRatings = store.getOrTrain(snapshot(1, 1), config);
        assertNotSame(first, changedRatings);
        var changedSettings = store.getOrTrain(snapshot(1, 1), new TrainingConfig(3, .02, .01, 3, 42, 2));
        assertNotSame(changedRatings, changedSettings);
    }

    @Test
    void cancellationAndListenerFailureKeepThePreviousModel() {
        var store = new MatrixFactorizationModelStore();
        var previous = store.getOrTrain(snapshot(1, 5), config);
        var cancelled = store.train(snapshot(2, 1), config, stats -> {}, () -> true);
        assertTrue(cancelled.cancelled());
        assertSame(previous, store.current().orElseThrow());
        assertThrows(IllegalStateException.class, () -> store.train(snapshot(2, 1), config,
                stats -> { throw new IllegalStateException("Listener failed"); }, () -> false));
        assertSame(previous, store.current().orElseThrow());
    }

    @Test
    void anOlderTrainingRequestCannotReplaceANewerCompletedModel() {
        var store = new MatrixFactorizationModelStore();
        var previous = store.getOrTrain(snapshot(1, 5), config);
        store.train(snapshot(2, 3), config, stats -> {
            if (stats.epoch() == 1) {
                assertSame(previous, store.current().orElseThrow());
                store.train(snapshot(3, 1), config, inner -> {}, () -> false);
            }
        }, () -> false);
        assertEquals(3, store.current().orElseThrow().snapshotRevision());
    }

    private static RatingSnapshot snapshot(long revision, int stars) {
        return RatingSnapshot.from(revision, List.of(new Rating(1, 1, stars), new Rating(2, 2, 3)));
    }
}
