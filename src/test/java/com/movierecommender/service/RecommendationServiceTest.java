package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.ScoredMovie;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecommendationServiceTest {
    private final InMemoryProfileRepository store = new InMemoryProfileRepository();

    private RecommendationService service(List<RecommendationStrategy> strategies) {
        return new RecommendationService(new FakeCatalogueService(), store, strategies);
    }

    private void ratingsFixture() {
        store.create("Douae");
        store.create("Aya");
        store.create("Omar");
        store.upsert(1, 1, 5);
        store.upsert(2, 2, 4);
        store.upsert(2, 3, 2);
        store.upsert(3, 2, 4);
    }

    @Test void baselineRanksFromRealRatingsAndExplainsTheSameValues() {
        ratingsFixture();
        var result = service(List.of(new BaselineRecommendationStrategy(10)))
                .recommend(1, "Community baseline", 12);
        assertEquals(11, result.items().size());
        var first = result.items().getFirst();
        assertEquals(2, first.movie().id());
        assertEquals(3.7916666666666665, first.score().predictedRating(), 1e-10);
        assertFalse(first.explanation().fallback());
        assertTrue(first.explanation().facts().contains("Observed ratings for this movie: 2"));
        assertEquals(4, result.ratingsRevision());
        assertFalse(result.items().stream().anyMatch(item -> item.movie().id() == 1));
    }

    @Test void unratedMoviesUseAnExplicitGlobalAverageFallback() {
        ratingsFixture();
        var result = service(List.of(new BaselineRecommendationStrategy(10)))
                .recommend(1, "Community baseline", 12);
        var fallback = result.items().stream().filter(item -> item.movie().id() == 4)
                .findFirst().orElseThrow();
        assertEquals(3.75, fallback.score().predictedRating(), 1e-10);
        assertTrue(fallback.explanation().fallback());
        assertTrue(fallback.explanation().facts().contains("Overall average: 3.750 / 5"));
    }

    @Test void zeroSmoothingExplainsTheMovieAverage() {
        ratingsFixture();
        var first = service(List.of(new BaselineRecommendationStrategy(0)))
                .recommend(1, "Community baseline", 1).items().getFirst();
        assertEquals(2, first.movie().id());
        assertEquals(4.0, first.score().predictedRating());
        assertEquals("Average of this movie's community ratings.", first.explanation().summary());
    }

    @Test void aNewSaveExcludesThatMovieOnTheNextRequest() {
        ratingsFixture();
        var recommendations = service(List.of(new BaselineRecommendationStrategy(10)));
        var previous = recommendations.recommend(1, "Community baseline", 12);
        assertTrue(previous.items().stream().anyMatch(item -> item.movie().id() == 4));
        store.upsert(1, 4, 3);
        var current = recommendations.recommend(1, "Community baseline", 12);
        assertFalse(current.items().stream().anyMatch(item -> item.movie().id() == 4));
        assertEquals(previous.ratingsRevision() + 1, current.ratingsRevision());
        assertTrue(previous.items().stream().anyMatch(item -> item.movie().id() == 4));
    }

    @Test void emptyRatingsProduceAnHonestEmptyResult() {
        store.create("Douae");
        var result = service(List.of(new BaselineRecommendationStrategy(10)))
                .recommend(1, "Community baseline", 12);
        assertTrue(result.items().isEmpty());
    }

    @Test void strategiesCanBeSelectedWithoutChangingTheFacade() {
        ratingsFixture();
        RecommendationStrategy fixture = new RecommendationStrategy() {
            public String name() { return "Fixture method"; }
            public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> movies,
                                                       int userId, int limit) {
                var movie = movies.stream().filter(item -> item.id() == 12).findFirst().orElseThrow();
                return List.of(new RecommendationItem(movie, new ScoredMovie(12, 3),
                        new RecommendationExplanation("Fixture evidence", List.of(), false)));
            }
        };
        var recommendations = service(List.of(new BaselineRecommendationStrategy(10), fixture));
        assertEquals(List.of("Community baseline", "Fixture method"), recommendations.availableMethods());
        var result = recommendations.recommend(1, "Fixture method", 5);
        assertEquals(12, result.items().getFirst().movie().id());
        assertEquals("Fixture evidence", result.items().getFirst().explanation().summary());
    }

    @Test void unknownMethodsAndDuplicateRegistrationsAreRejected() {
        var baseline = new BaselineRecommendationStrategy(10);
        var recommendations = service(List.of(baseline));
        assertThrows(IllegalArgumentException.class, () -> recommendations.recommend(1, "MF", 5));
        assertThrows(IllegalArgumentException.class, () -> service(List.of(baseline, baseline)));
    }

    @Test void snapshotsPreserveTheirOriginalRatingsAfterUpdates() {
        store.create("Douae");
        store.upsert(1, 1, 5);
        RatingSnapshot snapshot = store.load();
        store.upsert(1, 1, 2);
        assertEquals(5, snapshot.ratingsByUser(1).get(1));
        assertEquals(2, store.load().ratingsByUser(1).get(1));
        assertEquals(1, snapshot.revision());
        assertEquals(2, store.load().revision());
    }
}
