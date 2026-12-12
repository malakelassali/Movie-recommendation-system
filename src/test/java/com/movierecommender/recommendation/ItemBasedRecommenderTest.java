package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemBasedRecommenderTest {
    private static final double TOLERANCE = 1e-12;
    private final RatingSnapshot training = ItemMovieFixture.training();

    @Test
    void pearsonUsesFullMovieMeansAndOnlyTheUsersRatedNeighbours() {
        ItemBasedRecommender recommender = recommender(ItemSimilarityConfig.Metric.PEARSON, 10, 2);
        // Movie means are 11/4, 5/2 and 2; both supporting similarities are 1.
        assertEquals(19.0 / 8, recommender.predict(1, 30).orElseThrow(), TOLERANCE);
        assertEquals(27.0 / 8, recommender.predict(1, 50).orElseThrow(), TOLERANCE);
        assertEquals(List.of(new ScoredMovie(50, 27.0 / 8), new ScoredMovie(40, 3),
                new ScoredMovie(30, 19.0 / 8)), recommender.recommend(1, List.of(30, 40, 50), 3));
    }

    @Test
    void cosineUsesSharedRatersAndSimilarityWeightedDeviations() {
        double similarity = 20 / Math.sqrt(14.0 * 29);
        ItemBasedRecommender recommender = recommender(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        assertEquals(2 + (9.0 / 4 - similarity * 3.0 / 2) / (1 + similarity),
                recommender.predict(1, 30).orElseThrow(), TOLERANCE);
        assertEquals(3 + (similarity * 9.0 / 4 - 3.0 / 2) / (1 + similarity),
                recommender.predict(1, 50).orElseThrow(), TOLERANCE);
    }

    @Test
    void scoringLimitCountsOnlyNeighboursRatedByTheUserAndBreaksTiesByMovieId() {
        var result = recommender(ItemSimilarityConfig.Metric.PEARSON, 1, 2)
                .predictWithExplanation(1, 50);
        assertEquals(List.of(10), result.contributions().stream()
                .map(ItemBasedPrediction.Contribution::movieId).toList());
        assertEquals(5.25, result.unclampedRating().orElseThrow(), TOLERANCE);
        assertEquals(5, result.predictedRating().orElseThrow());
    }

    @Test
    void candidateCannotSupportItsOwnPrediction() {
        var result = recommender(ItemSimilarityConfig.Metric.COSINE, 10, 2)
                .predictWithExplanation(1, 10);
        assertEquals(List.of(20), result.contributions().stream()
                .map(ItemBasedPrediction.Contribution::movieId).toList());
    }

    @Test
    void explanationsReconstructTheScoresForBothMetrics() {
        for (var metric : ItemSimilarityConfig.Metric.values()) {
            ItemBasedRecommender recommender = recommender(metric, 10, 2);
            var result = recommender.predictWithExplanation(1, 30);
            assertEquals(1, result.userId());
            assertEquals(30, result.movieId());
            assertEquals(training.revision(), result.snapshotRevision());
            assertEquals(2, result.movieMean().orElseThrow());
            assertEquals(ItemBasedPrediction.FallbackReason.NONE, result.fallbackReason());
            assertEquals(List.of(10, 20), result.contributions().stream()
                    .map(ItemBasedPrediction.Contribution::movieId).toList());
            double weightedDeviation = 0;
            double totalWeight = 0;
            for (var contribution : result.contributions()) {
                assertEquals(3, contribution.overlap());
                assertEquals(training.ratingsByUser(1).get(contribution.movieId()), contribution.rating());
                assertEquals(training.movieMean(contribution.movieId()).orElseThrow(), contribution.movieMean());
                weightedDeviation += contribution.weightedDeviation();
                totalWeight += contribution.similarity();
            }
            assertTrue(result.contributions().get(0).weightedDeviation() > 0);
            assertTrue(result.contributions().get(1).weightedDeviation() < 0);
            assertEquals(result.movieMean().orElseThrow() + weightedDeviation / totalWeight,
                    result.unclampedRating().orElseThrow(), TOLERANCE);
            assertEquals(recommender.predict(1, 30), result.predictedRating());
            assertThrows(UnsupportedOperationException.class, result.contributions()::clear);
        }
    }

    @Test
    void zeroContributionsAreRetainedAndPredictionsClampAtBothEnds() {
        for (int stars : List.of(1, 3, 5)) {
            RatingSnapshot ratings = RatingSnapshot.from(8, List.of(
                    new Rating(1, 10, stars), new Rating(2, 10, 2), new Rating(3, 10, 4),
                    new Rating(2, 20, 1), new Rating(3, 20, 2),
                    new Rating(2, 30, 4), new Rating(3, 30, 5)));
            var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2);
            var recommender = new ItemBasedRecommender(ratings, config, 2, 0);
            var low = recommender.predictWithExplanation(1, 20);
            var high = recommender.predictWithExplanation(1, 30);
            if (stars == 1) {
                assertEquals(1.0 / 6, low.unclampedRating().orElseThrow(), TOLERANCE);
                assertEquals(1, low.predictedRating().orElseThrow());
            } else if (stars == 5) {
                assertEquals(35.0 / 6, high.unclampedRating().orElseThrow(), TOLERANCE);
                assertEquals(5, high.predictedRating().orElseThrow());
            } else {
                assertEquals(0, low.contributions().get(0).weightedDeviation(), TOLERANCE);
                assertEquals(1.5, low.predictedRating().orElseThrow());
            }
        }
    }

    @Test
    void overlapThresholdCountsCommonRatersRatherThanTheUsersHistory() {
        assertEquals(19.0 / 8, recommender(ItemSimilarityConfig.Metric.PEARSON, 2, 3)
                .predict(1, 30).orElseThrow(), TOLERANCE);
        var unsupported = recommender(ItemSimilarityConfig.Metric.COSINE, 2, 4)
                .predictWithExplanation(1, 30);
        assertEquals(ItemBasedPrediction.FallbackReason.NO_ELIGIBLE_NEIGHBOURS, unsupported.fallbackReason());
        assertEquals(new PopularityBaseline(training, 0).predict(30), unsupported.predictedRating());
    }

    @Test
    void fallbacksHaveNoInventedContributionsAndDistinguishTheirCauses() {
        var recommender = recommender(ItemSimilarityConfig.Metric.PEARSON, 2, 2);
        assertEquals(ItemBasedPrediction.FallbackReason.UNKNOWN_USER,
                recommender.predictWithExplanation(99, 30).fallbackReason());
        var unknown = recommender.predictWithExplanation(1, 999);
        assertEquals(ItemBasedPrediction.FallbackReason.UNKNOWN_MOVIE, unknown.fallbackReason());
        assertEquals(training.globalMean(), unknown.predictedRating());
        var opposite = recommender.predictWithExplanation(1, 40);
        assertEquals(ItemBasedPrediction.FallbackReason.NO_ELIGIBLE_NEIGHBOURS, opposite.fallbackReason());
        assertEquals(3, opposite.predictedRating().orElseThrow());
        assertTrue(opposite.contributions().isEmpty());
        assertTrue(opposite.unclampedRating().isEmpty());

        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 1, 2);
        var pruned = new ItemBasedRecommender(training, config, 1, 0).predictWithExplanation(1, 20);
        assertEquals(ItemBasedPrediction.FallbackReason.NO_RATING_SUPPORT, pruned.fallbackReason());
        assertTrue(pruned.contributions().isEmpty());
    }

    @Test
    void rankingExcludesRatedMoviesDeduplicatesAndKeepsStableScoreTies() {
        var recommender = recommender(ItemSimilarityConfig.Metric.PEARSON, 2, 2);
        List<Integer> candidates = new ArrayList<>(List.of(50, 20, 30, 40, 50, 10));
        assertEquals(List.of(50, 40), recommender.recommend(1, candidates, 2)
                .stream().map(ScoredMovie::movieId).toList());
        assertEquals(List.of(50, 20, 30, 40, 50, 10), candidates);
        var explained = recommender.recommendWithExplanations(1, candidates, 3);
        for (var result : explained) {
            assertEquals(recommender.predictWithExplanation(1, result.movieId()), result);
        }
        assertThrows(UnsupportedOperationException.class, explained::clear);
        assertTrue(recommender.recommend(1, List.of(10, 20), 3).isEmpty());
        assertTrue(recommender.recommend(1, List.of(30), 0).isEmpty());
        assertTrue(recommender.recommend(1, List.of(), 3).isEmpty());
        assertEquals(List.of(70, 80, 90), recommender.recommend(1, List.of(90, 70, 80), 3)
                .stream().map(ScoredMovie::movieId).toList());
        assertEquals(new PopularityBaseline(training, 0).recommend(99, candidates, 3),
                recommender.recommend(99, candidates, 3));
    }

    @Test
    void emptyTrainingDataHasNoScoreOrRecommendations() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2);
        var recommender = new ItemBasedRecommender(RatingSnapshot.from(0, List.of()), config, 2, 2);
        var result = recommender.predictWithExplanation(1, 10);
        assertEquals(ItemBasedPrediction.FallbackReason.NO_TRAINING_RATINGS, result.fallbackReason());
        assertTrue(result.predictedRating().isEmpty());
        assertTrue(result.contributions().isEmpty());
        assertTrue(recommender.recommend(1, List.of(10), 3).isEmpty());
    }

    @Test
    void cachedAndDirectPredictionsUseExactlyTheSameNeighbourPool() {
        for (var metric : ItemSimilarityConfig.Metric.values()) {
            for (int poolSize : List.of(1, 3, 10)) {
                var config = new ItemSimilarityConfig(metric, poolSize, 2);
                var direct = new ItemBasedRecommender(training, config, 1, 2);
                var built = new ItemSimilarityBuilder(training, config).build();
                var restored = new ItemSimilarityCache(built.snapshotRevision(), built.config(), built.rows());
                var cached = new ItemBasedRecommender(training, restored, 1, 2);
                for (int userId : List.of(1, 2, 3, 4, 99)) {
                    for (int movieId : List.of(10, 20, 30, 40, 50, 999)) {
                        assertEquals(direct.predictWithExplanation(userId, movieId),
                                cached.predictWithExplanation(userId, movieId));
                    }
                    assertEquals(direct.recommendWithExplanations(userId, List.of(10, 20, 30, 40, 50), 3),
                            cached.recommendWithExplanations(userId, List.of(10, 20, 30, 40, 50), 3));
                }
            }
        }
    }

    @Test
    void rejectsStaleCachesAndInvalidConfigurationOrRequests() {
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 3, 2);
        var cache = new ItemSimilarityBuilder(training, config).build();
        var newer = RatingSnapshot.from(8, training.ratings());
        assertThrows(IllegalArgumentException.class, () -> new ItemBasedRecommender(newer, cache, 2, 0));
        assertThrows(NullPointerException.class, () -> new ItemBasedRecommender(null, config, 2, 0));
        assertThrows(NullPointerException.class,
                () -> new ItemBasedRecommender(training, (ItemNeighbourSource) null, 2, 0));
        for (int limit : List.of(0, -1, 4)) {
            assertThrows(IllegalArgumentException.class,
                    () -> new ItemBasedRecommender(training, config, limit, 0));
        }
        for (double smoothing : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new ItemBasedRecommender(training, config, 2, smoothing));
        }
        var recommender = new ItemBasedRecommender(training, config, 2, 0);
        assertThrows(IllegalArgumentException.class, () -> recommender.predict(0, 30));
        assertThrows(IllegalArgumentException.class, () -> recommender.predict(1, -1));
        assertThrows(IllegalArgumentException.class, () -> recommender.recommend(0, List.of(30), 3));
        assertThrows(IllegalArgumentException.class, () -> recommender.recommend(1, List.of(30), -1));
        assertThrows(NullPointerException.class, () -> recommender.recommend(1, null, 3));
        for (List<Integer> candidates : List.of(List.of(0), List.of(-1), Arrays.asList(30, null))) {
            assertThrows(IllegalArgumentException.class, () -> recommender.recommend(1, candidates, 0));
        }
    }

    private ItemBasedRecommender recommender(ItemSimilarityConfig.Metric metric, int neighbours, int overlap) {
        return new ItemBasedRecommender(training, new ItemSimilarityConfig(metric, 10, overlap), neighbours, 0);
    }
}
