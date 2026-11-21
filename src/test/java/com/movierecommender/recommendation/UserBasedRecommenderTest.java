package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UserBasedRecommenderTest {
    private static final double TOLERANCE= 1e-12;
    private final RatingSnapshot training= TinyMovieFixture.training();

    @Test
    void pearsonPredictionsMatchTheHandCalculatedTopThree() {
        UserBasedRecommender recommender= pearson(training, 10, 2);
        // U1, U2 and U3 average 3. U2 and U3 have Pearson similarity 1 with U1.
        assertEquals(4.5, recommender.predict(1, 40).orElseThrow(), TOLERANCE);
        assertEquals(2.5, recommender.predict(1, 50).orElseThrow(), TOLERANCE);
        assertEquals(2, recommender.predict(1, 60).orElseThrow(), TOLERANCE);
        assertEquals(List.of(new ScoredMovie(40, 4.5), new ScoredMovie(50, 2.5),
                new ScoredMovie(60, 2)), recommender.recommend(1, TinyMovieFixture.MOVIE_IDS, 3));
    }

    @Test
    void cosineUsesSimilarityWeightsRatherThanAnUnweightedAverage() {
        UserBasedRecommender recommender= new UserBasedRecommender(
                training, new CosineSimilarity(), 2, 2, 2);
        double similarity= 31 / Math.sqrt(35.0*29);
        assertEquals(3 + (2 + similarity) / (1 + similarity),
                recommender.predict(1, 40).orElseThrow(), TOLERANCE);
        assertEquals(3 - similarity / (1+similarity),
                recommender.predict(1, 50).orElseThrow(), TOLERANCE);
        assertEquals(3 - 2 / (1 + similarity),
                recommender.predict(1, 60).orElseThrow(), TOLERANCE);
        assertEquals(List.of(40, 50, 60), recommender.recommend(1, TinyMovieFixture.MOVIE_IDS, 3)
                .stream().map(ScoredMovie::movieId).toList());
    }

    @Test
    void neighbourLimitBreaksEqualSimilaritiesByUserId() {
        UserBasedRecommender recommender= pearson(training, 1, 2);
        assertEquals(5, recommender.predict(1, 40).orElseThrow(), TOLERANCE);
        assertEquals(3, recommender.predict(1, 50).orElseThrow(), TOLERANCE);
        assertEquals(1, recommender.predict(1, 60).orElseThrow(), TOLERANCE);
    }

    @Test
    void predictionUsesFullUserMeansRatherThanOnlyTheSharedMovies() {
        RatingSnapshot ratings= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1), new Rating(1, 30, 4),
                new Rating(2, 10, 4), new Rating(2, 20, 2), new Rating(2, 40, 5)));
        assertEquals(14.0/3, pearson(ratings, 2, 2).predict(1, 40).orElseThrow(), TOLERANCE);
    }

    @Test
    void neighbourLimitCountsOnlyUsersWhoRatedTheCandidate() {
        RatingSnapshot ratings= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1),
                new Rating(2, 10, 5), new Rating(2, 20, 1),
                new Rating(3, 10, 4), new Rating(3, 20, 2), new Rating(3, 40, 5)));
        assertEquals(13.0 / 3, pearson(ratings, 1, 2).predict(1, 40).orElseThrow(), TOLERANCE);
    }

    @Test
    void tooLittleOverlapFallsBackToTheSmoothedMovieAverage() {
        UserBasedRecommender recommender= pearson(training, 10, 4);
        assertEquals((11 + 2*79.0 / 25) / 6,
                recommender.predict(1, 40).orElseThrow(), TOLERANCE);
    }

    @Test
    void oneSharedMovieDoesNotQualifyWhenTwoAreRequired() {
        RatingSnapshot ratings= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1),
                new Rating(2, 10, 5), new Rating(2, 40, 1)));
        UserBasedRecommender recommender= new UserBasedRecommender(
                ratings, new CosineSimilarity(), 2, 2, 0);
        assertEquals(1, recommender.predict(1, 40).orElseThrow(), TOLERANCE);
    }

    @Test
    void negativeZeroAndDisjointNeighboursDoNotSupplyPredictions() {
        for (List<Rating> other : List.of(
                List.of(new Rating(2, 10, 1), new Rating(2, 20, 5), new Rating(2, 40, 5)),
                List.of(new Rating(2, 10, 3), new Rating(2, 20, 3), new Rating(2, 40, 5)),
                List.of(new Rating(2, 30, 3), new Rating(2, 40, 5)))) {
            List<Rating> ratings= new ArrayList<>(other);
            ratings.add(new Rating(1, 10, 5));
            ratings.add(new Rating(1, 20, 1));
            UserBasedRecommender recommender= new UserBasedRecommender(
                    RatingSnapshot.from(1, ratings), new PearsonSimilarity(), 2, 2, 0);
            assertEquals(5, recommender.predict(1, 40).orElseThrow(), TOLERANCE);
        }
    }

    @Test
    void targetUserCannotBeTheirOwnNeighbour() {
        RatingSnapshot ratings= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1), new Rating(2, 10, 1)));
        assertEquals(3, new UserBasedRecommender(ratings, new PearsonSimilarity(), 2, 2, 0)
                .predict(1, 10).orElseThrow(), TOLERANCE);
    }

    @Test
    void predictionsStayWithinTheStarRange() {
        RatingSnapshot high= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 4),
                new Rating(2, 10, 2), new Rating(2, 20, 1), new Rating(2, 40, 5)));
        RatingSnapshot low = RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 2), new Rating(1, 20, 1),
                new Rating(2, 10, 5), new Rating(2, 20, 4), new Rating(2, 40, 1)));
        assertEquals(5, pearson(high, 2, 2).predict(1, 40).orElseThrow());
        assertEquals(1, pearson(low, 2, 2).predict(1, 40).orElseThrow());
    }

    @Test
    void newUsersReceiveTheBaselineAndUnknownMoviesUseTheGlobalMean() {
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        UserBasedRecommender recommender= pearson(training, 2, 2);
        assertEquals(baseline.recommend(99, TinyMovieFixture.MOVIE_IDS, 3),
                recommender.recommend(99, TinyMovieFixture.MOVIE_IDS, 3));
        assertEquals(79.0/25, recommender.predict(1, 999).orElseThrow(), TOLERANCE);
    }

    @Test
    void rankingExcludesRatedMoviesDeduplicatesCandidatesAndRespectsTheLimit() {
        UserBasedRecommender recommender= pearson(training, 2, 2);
        List<Integer> candidates= new ArrayList<>(List.of(60, 10, 50, 40, 40));
        List<ScoredMovie> result= recommender.recommend(1, candidates, 2);
        assertEquals(List.of(new ScoredMovie(40, 4.5), new ScoredMovie(50, 2.5)), result);
        assertEquals(List.of(60, 10, 50, 40, 40), candidates);
        assertThrows(UnsupportedOperationException.class, result::clear);
        assertTrue(recommender.recommend(1, List.of(10, 20, 30), 3).isEmpty());
        assertTrue(recommender.recommend(1, candidates, 0).isEmpty());
        assertTrue(recommender.recommend(1, List.of(), 3).isEmpty());
    }

    @Test
    void equalMovieScoresAreOrderedByMovieId() {
        assertEquals(List.of(70, 80, 90), pearson(training, 2, 2)
                .recommend(1, List.of(90, 80, 70), 3)
                .stream().map(ScoredMovie::movieId).toList());
    }

    @Test
    void emptyTrainingDataProducesNoPredictionsOrRecommendations() {
        UserBasedRecommender recommender= pearson(RatingSnapshot.from(0, List.of()), 2, 2);
        assertTrue(recommender.predict(1, 40).isEmpty());
        assertTrue(recommender.recommend(1, TinyMovieFixture.MOVIE_IDS, 3).isEmpty());
    }

    @Test
    void recommendationsReuseUserSimilaritiesAcrossCandidates() {
        int[] comparisons= {0};
        PearsonSimilarity metric= new PearsonSimilarity();
        UserBasedRecommender recommender= new UserBasedRecommender(training, (left, right) -> {
            comparisons[0]++;
            return metric.calculate(left, right);
        }, 2, 2, 2);
        recommender.recommend(1, TinyMovieFixture.MOVIE_IDS, 3);
        assertEquals(3, comparisons[0]);
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(NullPointerException.class, () -> pearson(null, 2, 2));
        assertThrows(NullPointerException.class,
                () -> new UserBasedRecommender(training, null, 2, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> pearson(training, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> pearson(training, -1, 2));
        assertThrows(IllegalArgumentException.class, () -> pearson(training, 2, 0));
        assertThrows(IllegalArgumentException.class, () -> pearson(training, 2, -1));
        for (double smoothing : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new UserBasedRecommender(
                    training, new PearsonSimilarity(), 2, 2, smoothing));
        }
    }

    @Test
    void rejectsInvalidPredictionAndRankingRequests() {
        UserBasedRecommender recommender= pearson(training, 2, 2);
        assertThrows(IllegalArgumentException.class, () -> recommender.predict(0, 40));
        assertThrows(IllegalArgumentException.class, () -> recommender.predict(1, -1));
        assertThrows(IllegalArgumentException.class, () -> recommender.recommend(0, List.of(40), 3));
        assertThrows(IllegalArgumentException.class, () -> recommender.recommend(1, List.of(40), -1));
        assertThrows(NullPointerException.class, () -> recommender.recommend(1, null, 3));
        for (List<Integer> candidates : List.of(List.of(0), List.of(-1), Arrays.asList(40, null))) {
            assertThrows(IllegalArgumentException.class, () -> recommender.recommend(1, candidates, 3));
            assertThrows(IllegalArgumentException.class, () -> recommender.recommend(1, candidates, 0));
        }
    }

    @Test
    void explanationContainsTheActualSelectedNeighboursAndReconstructsBothMetrics() {
        for (var metric : List.of(new PearsonSimilarity(), new CosineSimilarity())) {
            UserBasedRecommender recommender = new UserBasedRecommender(training, metric, 2, 2, 2);
            UserBasedPrediction result = recommender.predictWithExplanation(1, 40);
            assertEquals(1, result.userId());
            assertEquals(40, result.movieId());
            assertEquals(training.revision(), result.snapshotRevision());
            assertEquals(UserBasedPrediction.FallbackReason.NONE, result.fallbackReason());
            assertEquals(List.of(2, 3), result.contributions().stream()
                    .map(UserBasedPrediction.Contribution::userId).toList());
            double weightedDeviation = 0;
            double totalWeight = 0;
            for (var contribution : result.contributions()) {
                assertEquals(3, contribution.overlap());
                assertEquals(metric.calculate(training.ratingsByUser(1),
                                training.ratingsByUser(contribution.userId())),
                        contribution.similarity(), TOLERANCE);
                assertEquals(training.ratingsByMovie(40).get(contribution.userId()), contribution.rating());
                assertEquals(training.userMean(contribution.userId()).orElseThrow(), contribution.userMean());
                weightedDeviation += contribution.weightedDeviation();
                totalWeight += contribution.similarity();
            }
            assertEquals(result.userMean().orElseThrow() + weightedDeviation / totalWeight,
                    result.unclampedRating().orElseThrow(), TOLERANCE);
            assertEquals(recommender.predict(1, 40), result.predictedRating());
            assertThrows(UnsupportedOperationException.class, result.contributions()::clear);
        }
    }

    @Test
    void explanationsRetainZeroAndNegativeContributionsUsedInScoring() {
        UserBasedRecommender recommender = pearson(training, 2, 2);
        var result = recommender.predictWithExplanation(1, 50);
        assertEquals(0, result.contributions().get(0).weightedDeviation(), TOLERANCE);
        assertEquals(-1, result.contributions().get(1).weightedDeviation(), TOLERANCE);
        assertEquals(2.5, result.predictedRating().orElseThrow(), TOLERANCE);
        assertEquals(List.of(2), pearson(training, 1, 2).predictWithExplanation(1, 40)
                .contributions().stream().map(UserBasedPrediction.Contribution::userId).toList());
    }

    @Test
    void explanationsDistinguishFallbackReasonsWithoutInventingNeighbourEvidence() {
        UserBasedRecommender recommender = pearson(training, 2, 2);
        assertEquals(UserBasedPrediction.FallbackReason.UNKNOWN_USER,
                recommender.predictWithExplanation(99, 40).fallbackReason());
        assertEquals(UserBasedPrediction.FallbackReason.INSUFFICIENT_HISTORY,
                pearson(training, 2, 4).predictWithExplanation(1, 40).fallbackReason());
        var unsupported = recommender.predictWithExplanation(1, 999);
        assertEquals(UserBasedPrediction.FallbackReason.NO_RATING_SUPPORT, unsupported.fallbackReason());
        assertEquals(new PopularityBaseline(training, 2).predict(999), unsupported.predictedRating());
        assertTrue(unsupported.unclampedRating().isEmpty());
        assertTrue(unsupported.contributions().isEmpty());

        RatingSnapshot disjoint = RatingSnapshot.from(9, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1), new Rating(2, 40, 4)));
        assertEquals(UserBasedPrediction.FallbackReason.NO_ELIGIBLE_NEIGHBOURS,
                pearson(disjoint, 2, 2).predictWithExplanation(1, 40).fallbackReason());
        var empty = pearson(RatingSnapshot.from(0, List.of()), 2, 2).predictWithExplanation(1, 40);
        assertEquals(UserBasedPrediction.FallbackReason.NO_TRAINING_RATINGS, empty.fallbackReason());
        assertTrue(empty.predictedRating().isEmpty());
        assertTrue(empty.contributions().isEmpty());
    }

    @Test
    void explanationRetainsUnclampedScoreSoTheFinalRatingCanBeReconstructed() {
        RatingSnapshot high = RatingSnapshot.from(12, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 4),
                new Rating(2, 10, 2), new Rating(2, 20, 1), new Rating(2, 40, 5)));
        var result = pearson(high, 2, 2).predictWithExplanation(1, 40);
        assertEquals(41.0 / 6, result.unclampedRating().orElseThrow(), TOLERANCE);
        assertEquals(5, result.predictedRating().orElseThrow());
    }

    @Test
    void explainedRankingMatchesScoresAndReusesSimilarities() {
        int[] comparisons = {0};
        PearsonSimilarity metric = new PearsonSimilarity();
        UserBasedRecommender recommender = new UserBasedRecommender(training, (left, right) -> {
            comparisons[0]++;
            return metric.calculate(left, right);
        }, 2, 2, 2);
        var results = recommender.recommendWithExplanations(1, List.of(10, 60, 50, 40, 40), 2);
        assertEquals(3, comparisons[0]);
        assertEquals(List.of(40, 50), results.stream().map(UserBasedPrediction::movieId).toList());
        for (var result : results) {
            assertEquals(pearson(training, 2, 2).predictWithExplanation(1, result.movieId()), result);
        }
        assertThrows(UnsupportedOperationException.class, results::clear);
        assertTrue(recommender.recommendWithExplanations(1, List.of(10, 20, 30), 3).isEmpty());
        assertTrue(recommender.recommendWithExplanations(1, List.of(40), 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> recommender.predictWithExplanation(0, 40));
        assertThrows(IllegalArgumentException.class,
                () -> recommender.recommendWithExplanations(1, List.of(-1), 0));
    }

    private static UserBasedRecommender pearson(RatingSnapshot ratings, int neighbours, int minOverlap) {
        return new UserBasedRecommender(ratings, new PearsonSimilarity(), neighbours, minOverlap, 2);
    }
}
