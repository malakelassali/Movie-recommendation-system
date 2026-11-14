package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PopularityBaselineTest {
    private final RatingSnapshot training= RatingSnapshot.from(7, List.of(
            new Rating(1, 10, 5), new Rating(1, 20, 1),
            new Rating(2, 10, 3), new Rating(2, 30, 5), new Rating(3, 30, 1)));

    @Test
    void shrinksMovieMeansTowardTheTrainingGlobalMean() {
        // Global mean = 3; movie 10 has two ratings with mean 4.
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        assertEquals(3.5, baseline.predict(10).orElseThrow(), 1e-12);
        assertEquals(7.0 / 3, baseline.predict(20).orElseThrow(), 1e-12);
    }

    @Test
    void zeroSmoothingUsesObservedMovieMeans() {
        assertEquals(4, new PopularityBaseline(training, 0).predict(10).orElseThrow());
    }

    @Test
    void anUnratedMovieFallsBackToTheGlobalMean() {
        assertEquals(3, new PopularityBaseline(training, 2).predict(40).orElseThrow());
        assertEquals(3, new PopularityBaseline(training, 0).predict(40).orElseThrow());
    }

    @Test
    void excludesRatedMoviesDeduplicatesCandidatesAndBreaksTiesById() {
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        List<Integer> candidates= new ArrayList<>(List.of(40, 30, 20, 10, 30));
        List<ScoredMovie> results= baseline.recommend(1, candidates, 10);
        assertEquals(List.of(30, 40), results.stream().map(ScoredMovie::movieId).toList());
        assertEquals(List.of(40, 30, 20, 10, 30), candidates);
        assertThrows(UnsupportedOperationException.class, results::clear);
    }

    @Test
    void newUsersReceiveRankedCandidatesAndLimitIsRespected() {
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        assertEquals(List.of(10, 30, 40), baseline.recommend(99, List.of(40, 30, 20, 10), 3)
                .stream().map(ScoredMovie::movieId).toList());
        assertTrue(baseline.recommend(99, List.of(10), 0).isEmpty());
        assertTrue(baseline.recommend(99, List.of(), 10).isEmpty());
    }

    @Test
    void emptyTrainingDataDoesNotInventPredictions() {
        PopularityBaseline baseline= new PopularityBaseline(RatingSnapshot.from(0, List.of()), 2);
        assertTrue(baseline.predict(10).isEmpty());
        assertTrue(baseline.recommend(1, List.of(10, 20), 10).isEmpty());
    }

    @Test
    void rejectsInvalidConfigurationAndRequests() {
        assertThrows(IllegalArgumentException.class, () -> new PopularityBaseline(training, -1));
        assertThrows(IllegalArgumentException.class, () -> new PopularityBaseline(training, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new PopularityBaseline(training, Double.POSITIVE_INFINITY));
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        assertThrows(IllegalArgumentException.class, () -> baseline.predict(0));
        assertThrows(IllegalArgumentException.class, () -> baseline.recommend(0, List.of(10), 1));
        assertThrows(IllegalArgumentException.class, () -> baseline.recommend(1, List.of(10), -1));
        assertThrows(IllegalArgumentException.class, () -> baseline.recommend(1, List.of(0), 1));
    }

    @Test
    void predictionUsesOnlyTheSuppliedTrainingSnapshot() {
        List<Rating> source= new ArrayList<>(training.ratings());
        PopularityBaseline baseline= new PopularityBaseline(RatingSnapshot.from(7, source), 2);
        source.add(new Rating(4, 10, 1));
        assertEquals(3.5, baseline.predict(10).orElseThrow(), 1e-12);
    }

    @Test
    void moreRatingsGiveAnEquallyRatedMovieMoreWeight() {
        RatingSnapshot observations= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 5),
                new Rating(2, 20, 5), new Rating(3, 20, 5), new Rating(4, 30, 1)));
        PopularityBaseline baseline= new PopularityBaseline(observations, 2);
        assertEquals(4.68, baseline.predict(20).orElseThrow(), 1e-12);
        assertEquals(13.4 / 3, baseline.predict(10).orElseThrow(), 1e-12);
        assertEquals(List.of(20, 10), baseline.recommend(99, List.of(10, 20), 2)
                .stream().map(ScoredMovie::movieId).toList());
    }

    @Test
    void rankingStaysWithinTheSuppliedCatalogueAndCanExcludeEveryCandidate() {
        PopularityBaseline baseline= new PopularityBaseline(training, 2);
        assertTrue(baseline.recommend(1, List.of(10, 20), 10).isEmpty());
        assertEquals(List.of(new ScoredMovie(40, 3)), baseline.recommend(99, List.of(40), 10));
    }

    @Test
    void constantRatingDatasetsPreserveScaleBoundaries() {
        for (int stars : List.of(1, 5)) {
            PopularityBaseline baseline= new PopularityBaseline(
                    RatingSnapshot.from(0, List.of(new Rating(1, 10, stars))), 2);
            assertEquals(stars, baseline.predict(10).orElseThrow());
            assertEquals(stars, baseline.predict(99).orElseThrow());
            assertEquals(stars, baseline.recommend(2, List.of(10), 1).getFirst().predictedRating());
        }
    }

    @Test
    void handlesMovieLensSizedInputWithDistinctUnseenCandidates() {
        List<Rating> observations= new ArrayList<>();
        for (int user= 1; user <= 100; user++) {
            for (int movie= 1; movie <= 1000; movie++) {
                observations.add(new Rating(user, movie, 3));
            }
        }
        List<Integer> catalogue= java.util.stream.IntStream.rangeClosed(1, 1682).boxed().toList();
        PopularityBaseline baseline= new PopularityBaseline(RatingSnapshot.from(1, observations), 10);
        assertEquals(3, baseline.predict(1).orElseThrow());
        assertEquals(java.util.stream.IntStream.rangeClosed(1001, 1010).boxed().toList(),
                baseline.recommend(1, catalogue, 10).stream().map(ScoredMovie::movieId).toList());
        assertEquals(java.util.stream.IntStream.rangeClosed(1, 10).boxed().toList(),
                baseline.recommend(101, catalogue, 10).stream().map(ScoredMovie::movieId).toList());
    }
}
