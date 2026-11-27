package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.PopularityBaseline;
import com.movierecommender.recommendation.TinyMovieFixture;
import com.movierecommender.recommendation.UserBasedRecommender;
import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;
import com.movierecommender.recommendation.similarity.Similarity;

import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UserBasedRecommendationStrategyTest {
    private final RatingSnapshot snapshot = TinyMovieFixture.training();
    private final List<Movie> movies = TinyMovieFixture.MOVIE_IDS.stream()
            .map(id -> new Movie(id, "Movie " + id, OptionalInt.of(1995), List.of()))
            .toList();

    private UserBasedRecommendationStrategy strategy(Similarity metric) {
        return new UserBasedRecommendationStrategy("Fixture method", metric, 2, 2, 2);
    }

    @Test
    void bothAdaptersPreserveTheEngineScoresAndRanking() {
        for (Similarity metric : List.of(new CosineSimilarity(), new PearsonSimilarity())) {
            var expected = new UserBasedRecommender(snapshot, metric, 2, 2, 2)
                    .recommend(1, TinyMovieFixture.MOVIE_IDS, 3);
            var actual = strategy(metric).recommend(snapshot, movies, 1, 3);
            assertEquals(expected, actual.stream().map(RecommendationItem::score).toList());
            assertEquals(List.of(40, 50, 60), actual.stream()
                    .map(item -> item.movie().id()).toList());
            assertFalse(actual.getFirst().explanation().fallback());
        }
    }

    @Test
    void evidenceKeepsTheActualZeroAndNegativeContributions() {
        var item = strategy(new PearsonSimilarity()).recommend(snapshot, movies, 1, 6)
                .stream().filter(result -> result.movie().id() == 50).findFirst().orElseThrow();
        assertEquals(2.5, item.score().predictedRating(), 1e-12);
        assertTrue(item.explanation().facts().stream()
                .anyMatch(fact -> fact.contains("weighted deviation: +0.000")));
        assertTrue(item.explanation().facts().stream()
                .anyMatch(fact -> fact.contains("weighted deviation: -1.000")));
        assertTrue(item.explanation().facts().contains("Score before clamping: 2.500"));
    }

    @Test
    void unknownUserFallsBackWithoutInventingSimilarUsers() {
        var actual = strategy(new PearsonSimilarity()).recommend(snapshot, movies, 99, 3);
        assertEquals(new PopularityBaseline(snapshot, 2)
                .recommend(99, TinyMovieFixture.MOVIE_IDS, 3),
                actual.stream().map(RecommendationItem::score).toList());
        assertTrue(actual.stream().allMatch(item -> item.explanation().fallback()));
        assertTrue(actual.getFirst().explanation().facts().contains("Fallback reason: UNKNOWN_USER"));
        assertTrue(actual.getFirst().explanation().facts().stream()
                .noneMatch(fact -> fact.contains("Similar user #")));
    }

    @Test
    void insufficientHistoryIsExplicitAndEmptySnapshotsHaveNoScores() {
        var strict = new UserBasedRecommendationStrategy("Strict", new PearsonSimilarity(), 2, 4, 2);
        var actual = strict.recommend(snapshot, movies, 1, 3);
        assertTrue(actual.getFirst().explanation().facts()
                .contains("Fallback reason: INSUFFICIENT_HISTORY"));
        assertTrue(strategy(new CosineSimilarity())
                .recommend(RatingSnapshot.from(0, List.of()), movies, 1, 3).isEmpty());
    }

    @Test
    void facadeRegistersAllThreeRealMethods() {
        var service = new RecommendationService(
                new CatalogueService() {
                    public List<Movie> search(String q, String genre, int offset, int limit) {
                        return movies.stream().skip(offset).limit(limit).toList();
                    }
                    public List<String> genres() { return List.of(); }
                },
                () -> snapshot,
                List.of(new BaselineRecommendationStrategy(2),
                        new UserBasedRecommendationStrategy("User-based cosine",
                                new CosineSimilarity(), 2, 2, 2),
                        new UserBasedRecommendationStrategy("User-based Pearson",
                                new PearsonSimilarity(), 2, 2, 2)));
        assertEquals(List.of("Community baseline", "User-based cosine", "User-based Pearson"),
                service.availableMethods());
        for (String method : service.availableMethods()) {
            var result = service.recommend(1, method, 3);
            assertEquals(snapshot.revision(), result.ratingsRevision());
            assertTrue(result.items().stream().noneMatch(item ->
                    snapshot.ratingsByUser(1).containsKey(item.movie().id())));
        }
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () ->
                new UserBasedRecommendationStrategy("", new CosineSimilarity(), 2, 2, 2));
        assertThrows(NullPointerException.class, () ->
                new UserBasedRecommendationStrategy("Method", null, 2, 2, 2));
        assertThrows(IllegalArgumentException.class, () ->
                new UserBasedRecommendationStrategy("Method", new CosineSimilarity(), 0, 2, 2));
        assertThrows(IllegalArgumentException.class, () ->
                new UserBasedRecommendationStrategy("Method", new CosineSimilarity(), 2, 0, 2));
        assertThrows(IllegalArgumentException.class, () ->
                new UserBasedRecommendationStrategy("Method", new CosineSimilarity(), 2, 2, Double.NaN));
    }
}
