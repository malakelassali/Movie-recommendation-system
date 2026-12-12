package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.TinyMovieFixture;
import com.movierecommender.recommendation.TrainingConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RecommendationEvidenceTest {
    private final RatingSnapshot training = TinyMovieFixture.training();
    private final TrainingConfig config = new TrainingConfig(2, .02, .01, 4, 42, 2);
    private final List<Movie> movies = TinyMovieFixture.MOVIE_IDS.stream()
            .map(id -> new Movie(id, "Movie " + id, OptionalInt.empty(), List.of())).toList();

    @Test
    void allRegisteredMethodsReturnTraceableEvidenceAndHandleNewUsers() {
        var methods = RecommendationMethods.defaults(new MatrixFactorizationModelStore(), config);
        assertEquals(6, methods.size());
        var service = new RecommendationService(catalogue(), () -> training, methods);
        for (String method : service.availableMethods()) {
            for (int user : List.of(1, 999)) {
                var result = service.recommend(user, method, 3);
                assertFalse(result.items().isEmpty());
                assertFalse(result.isStale());
                for (var item : result.items()) {
                    var evidence = item.explanation().evidence().orElseThrow();
                    assertEquals(method, evidence.method());
                    assertEquals(user, evidence.userId());
                    assertEquals(item.movie().id(), evidence.movieId());
                    assertEquals(item.score().predictedRating(), evidence.predictedRating().orElseThrow());
                    assertFalse(training.ratingsByUser(user).containsKey(item.movie().id()));
                    if (user == 999 && evidence.kind() != Explanation.Kind.BASELINE) {
                        assertEquals(Explanation.FallbackReason.UNKNOWN_USER, evidence.fallbackReason());
                        assertTrue(evidence.supportingContributions().isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void fixedFactorModelsReportTheirActualRevisionAndExcludeNewRatings() {
        var model = MatrixFactorizationRecommender.fit(training, config);
        var latestRatings = new ArrayList<>(training.ratings());
        latestRatings.add(new Rating(1, 40, 5));
        var latest = RatingSnapshot.from(2, latestRatings);
        var strategy = new MatrixFactorizationRecommendationStrategy("MF", () -> Optional.of(model), 2);
        var service = new RecommendationService(catalogue(), () -> latest, List.of(strategy));
        var result = service.recommend(1, "MF", 3);
        assertTrue(result.isStale());
        assertEquals(2, result.latestRatingsRevision());
        assertFalse(result.items().stream().anyMatch(item -> item.movie().id() == 40));
        assertTrue(result.items().stream().allMatch(item -> result.isStale(item)
                && item.explanation().evidence().orElseThrow().snapshotRevision() == 1));
    }

    @Test
    void missingModelsUseAnExplicitBaselineRatherThanPretendingToBeTrained() {
        var strategy = new MatrixFactorizationRecommendationStrategy("MF", Optional::empty, 2);
        for (var item : strategy.recommend(training, movies, 1, 3)) {
            var evidence = item.explanation().evidence().orElseThrow();
            assertEquals(Explanation.FallbackReason.MODEL_NOT_TRAINED, evidence.fallbackReason());
            assertTrue(item.explanation().fallback());
            assertTrue(evidence.factors().isEmpty());
        }
        assertTrue(strategy.recommend(RatingSnapshot.from(0, List.of()), movies, 1, 3).isEmpty());
    }

    @Test
    void savesDuringScoringAreExcludedAndMarkTheResultAsStale() {
        var latestRatings = new ArrayList<>(training.ratings());
        latestRatings.add(new Rating(1, 40, 5));
        var latest = RatingSnapshot.from(2, latestRatings);
        var loads = new AtomicInteger();
        var service = new RecommendationService(catalogue(),
                () -> loads.getAndIncrement() == 0 ? training : latest,
                List.of(new BaselineRecommendationStrategy(2)));
        var result = service.recommend(1, "Community baseline", 3);
        assertTrue(result.isStale());
        assertEquals(1, result.ratingsRevision());
        assertEquals(2, result.latestRatingsRevision());
        assertFalse(result.items().stream().anyMatch(item -> item.movie().id() == 40));
    }

    @Test
    void aNewFactorUserUsesTheBaselineUntilTheirRatingsAreTrained() {
        var models = new MatrixFactorizationModelStore();
        models.getOrTrain(training, config);
        var ratings = new ArrayList<>(training.ratings());
        ratings.add(new Rating(99, 60, 5));
        var latest = RatingSnapshot.from(2, ratings);
        var strategy = new MatrixFactorizationRecommendationStrategy("MF", models::current, 2);
        var before = strategy.recommend(latest, movies, 99, 3);
        assertTrue(before.stream().allMatch(item -> item.explanation().evidence().orElseThrow()
                .fallbackReason() == Explanation.FallbackReason.UNKNOWN_USER));
        assertFalse(before.stream().anyMatch(item -> item.movie().id() == 60));
        models.train(latest, config, stats -> {}, () -> false);
        var after = strategy.recommend(latest, movies, 99, 3);
        assertTrue(after.stream().allMatch(item -> !item.explanation().fallback()
                && item.explanation().evidence().orElseThrow().snapshotRevision() == 2));
    }

    @Test
    void autoTrainingRefreshesTheModelAfterRatingsChange() {
        var models = new MatrixFactorizationModelStore();
        var strategy = new MatrixFactorizationRecommendationStrategy("MF", models, config);
        strategy.recommend(training, movies, 1, 3);
        var first = models.current().orElseThrow();
        var changed = new ArrayList<>(training.ratings());
        changed.add(new Rating(1, 40, 5));
        var latest = RatingSnapshot.from(2, changed);
        var items = strategy.recommend(latest, movies, 1, 3);
        assertNotSame(first, models.current().orElseThrow());
        assertEquals(2, models.current().orElseThrow().snapshotRevision());
        assertFalse(items.stream().anyMatch(item -> item.movie().id() == 40));
        assertTrue(items.stream().allMatch(item -> item.explanation().evidence().orElseThrow().snapshotRevision() == 2));
    }

    @Test
    void displayRecordsRejectEvidenceForAnotherScoreOrUser() {
        var item = new UserBasedRecommendationStrategy("User", new com.movierecommender.recommendation.similarity.PearsonSimilarity(),
                2, 2, 2).recommend(training, movies, 1, 3).getFirst();
        assertThrows(IllegalArgumentException.class, () -> new RecommendationItem(item.movie(),
                new com.movierecommender.recommendation.ScoredMovie(item.movie().id(), 1), item.explanation()));
        assertThrows(IllegalArgumentException.class, () -> new RecommendationResult(999, "User", 1, List.of(item)));
        assertThrows(IllegalArgumentException.class, () -> new RecommendationResult(1, "Another method", 1, List.of(item)));
    }

    private CatalogueService catalogue() {
        return new CatalogueService() {
            public List<Movie> search(String title, String genre, int offset, int limit) {
                return movies.stream().skip(offset).limit(limit).toList();
            }
            public List<String> genres() { return List.of(); }
        };
    }
}
