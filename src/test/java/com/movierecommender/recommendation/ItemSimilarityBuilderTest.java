package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemSimilarityBuilderTest {
    private static final double TOLERANCE = 1e-12;
    private final RatingSnapshot training = ItemMovieFixture.training();

    @Test
    void buildsDirectedTopNeighboursWithCommonRaterCountsAndStableOrdering() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 2, 2);
        var builder = new ItemSimilarityBuilder(training, config);
        var cache = builder.build();
        assertEquals(training.revision(), cache.snapshotRevision());
        assertEquals(config, cache.config());
        assertEquals(config.fingerprint(), cache.config().fingerprint());
        assertEquals(List.of(10, 20), cache.neighbours(30).stream().map(ItemNeighbour::neighbourId).toList());
        assertEquals(1, cache.neighbours(30).get(0).similarity(), TOLERANCE);
        assertEquals(3, cache.neighbours(30).get(0).overlap());
        for (int movieId : training.movieIds()) {
            assertEquals(builder.neighbours(movieId), cache.neighbours(movieId));
            assertTrue(cache.neighbours(movieId).size() <= 2);
            assertTrue(cache.neighbours(movieId).stream().allMatch(row -> row.movieId() == movieId
                    && row.neighbourId() != movieId && row.similarity() > 0 && row.overlap() >= 2));
        }
        assertTrue(cache.neighbours(999).isEmpty());
        assertThrows(UnsupportedOperationException.class, cache.rows()::clear);
        assertThrows(UnsupportedOperationException.class, cache.neighbours(30)::clear);
    }

    @Test
    void cosineMatchesIndependentSharedRaterCalculations() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        var rows = new ItemSimilarityBuilder(training, config).neighbours(30);
        var ten = rows.stream().filter(row -> row.neighbourId() == 10).findFirst().orElseThrow();
        var twenty = rows.stream().filter(row -> row.neighbourId() == 20).findFirst().orElseThrow();
        assertEquals(1, ten.similarity(), TOLERANCE);
        assertEquals(20 / Math.sqrt(14.0 * 29), twenty.similarity(), TOLERANCE);
    }

    @Test
    void excludesDisjointSparseConstantAndNegativePearsonNeighbours() {
        RatingSnapshot ratings = RatingSnapshot.from(3, List.of(
                new Rating(1, 10, 1), new Rating(2, 10, 3),
                new Rating(1, 20, 5), new Rating(2, 20, 1),
                new Rating(1, 30, 3), new Rating(2, 30, 3),
                new Rating(3, 40, 4), new Rating(1, 50, 2)));
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2);
        assertTrue(new ItemSimilarityBuilder(ratings, config).neighbours(10).isEmpty());
        var cosine = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        assertEquals(List.of(30, 20), new ItemSimilarityBuilder(ratings, cosine).neighbours(10)
                .stream().map(ItemNeighbour::neighbourId).toList());
    }

    @Test
    void poolSizeIsAppliedBeforeFilteringForTheActiveUsersRatings() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 1, 2);
        var builder = new ItemSimilarityBuilder(training, config);
        assertEquals(List.of(30), builder.neighbours(20).stream().map(ItemNeighbour::neighbourId).toList());
        assertEquals(List.of(10), builder.neighbours(30).stream().map(ItemNeighbour::neighbourId).toList());
        assertFalse(builder.neighbours(20).stream().anyMatch(row -> row.neighbourId() == 10));
    }

    @Test
    void emptySnapshotsAndUnobservedMoviesHaveNoNeighbours() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        var builder = new ItemSimilarityBuilder(RatingSnapshot.from(0, List.of()), config);
        assertTrue(builder.build().rows().isEmpty());
        assertTrue(builder.neighbours(10).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> builder.neighbours(0));
    }

    @Test
    void fingerprintsDistinguishMetricPoolSizeAndOverlapPolicy() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        assertTrue(config.fingerprint().matches("[0-9a-f]{64}"));
        assertEquals(config.fingerprint(), new ItemSimilarityConfig(
                ItemSimilarityConfig.Metric.COSINE, 10, 2).fingerprint());
        assertNotEquals(config.fingerprint(), new ItemSimilarityConfig(
                ItemSimilarityConfig.Metric.PEARSON, 10, 2).fingerprint());
        assertNotEquals(config.fingerprint(), new ItemSimilarityConfig(
                ItemSimilarityConfig.Metric.COSINE, 11, 2).fingerprint());
        assertNotEquals(config.fingerprint(), new ItemSimilarityConfig(
                ItemSimilarityConfig.Metric.COSINE, 10, 3).fingerprint());
        assertThrows(NullPointerException.class, () -> new ItemSimilarityConfig(null, 10, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 0, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 0));
        assertThrows(NullPointerException.class, () -> new ItemSimilarityBuilder(null, config));
        assertThrows(NullPointerException.class, () -> new ItemSimilarityBuilder(training, null));
    }

    @Test
    void restoredCacheCopiesRowsAndRejectsDuplicateOrIncompatibleRows() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 1, 2);
        var first = new ItemNeighbour(10, 20, 0.8, 3);
        List<ItemNeighbour> rows = new ArrayList<>(List.of(first));
        var cache = new ItemSimilarityCache(7, config, rows);
        rows.clear();
        assertEquals(List.of(first), cache.rows());
        assertThrows(IllegalArgumentException.class,
                () -> new ItemSimilarityCache(7, config, List.of(first, first)));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemSimilarityCache(7, config, List.of(first, new ItemNeighbour(10, 30, 0.7, 3))));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemSimilarityCache(7, config, List.of(new ItemNeighbour(10, 20, 0.8, 1))));
        assertThrows(IllegalArgumentException.class, () -> new ItemSimilarityCache(-1, config, List.of()));
        assertThrows(IllegalArgumentException.class, () -> cache.neighbours(-1));
    }

    @Test
    void rowsRejectInvalidIdsWeightsAndOverlap() {
        assertThrows(IllegalArgumentException.class, () -> new ItemNeighbour(0, 20, 0.8, 2));
        assertThrows(IllegalArgumentException.class, () -> new ItemNeighbour(10, 10, 0.8, 2));
        assertThrows(IllegalArgumentException.class, () -> new ItemNeighbour(10, 20, 0.8, 0));
        for (double weight : new double[]{0, -1, 1.1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new ItemNeighbour(10, 20, weight, 2));
        }
    }
}
