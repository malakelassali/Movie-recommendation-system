package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.TinyMovieFixture;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TrainingRecommendationIntegrationTest {
    private final RatingSnapshot training = TinyMovieFixture.training();
    private final List<Movie> movies = TinyMovieFixture.MOVIE_IDS.stream()
            .map(id -> new Movie(id, "Movie " + id, OptionalInt.empty(), List.of())).toList();

    @Test
    void theTrainingModelUsesSharedEvidenceAndKeepsTheRetrainingWarning() {
        var completed = new AtomicReference<MatrixFactorizationRecommender>();
        var service = new RecommendationService(catalogue(), () -> training,
                RecommendationMethods.withTrainedModel(completed::get));
        assertEquals(6, service.availableMethods().size());
        assertThrows(MatrixFactorizationStrategy.ModelUnavailableException.class,
                () -> service.recommend(1, "Matrix factorization", 3));
        var model = MatrixFactorizationRecommender.fit(training, RecommendationMethods.trainingConfig());
        completed.set(model);
        var result = service.recommend(1, "Matrix factorization", 3);
        assertFalse(result.isStale());
        assertEquals(model.snapshotRevision(), result.modelRevision());
        assertEquals(33, model.completedEpochs());
        for (var item : result.items()) {
            var evidence = item.explanation().evidence().orElseThrow();
            assertEquals(Explanation.Kind.MATRIX_FACTORIZATION, evidence.kind());
            assertEquals(model.predict(1, item.movie().id()).orElseThrow(), item.score().predictedRating());
            assertTrue(evidence.factors().isPresent());
        }
    }

    @Test
    void aSaveDuringScoringKeepsTheModelAndLatestSnapshotRevisionsSeparate() {
        var model = MatrixFactorizationRecommender.fit(training, RecommendationMethods.trainingConfig());
        var ratings = new ArrayList<>(training.ratings());
        ratings.add(new Rating(1, 40, 5));
        var latest = RatingSnapshot.from(2, ratings);
        var loads = new AtomicInteger();
        var service = new RecommendationService(catalogue(),
                () -> loads.getAndIncrement() == 0 ? training : latest,
                RecommendationMethods.withTrainedModel(() -> model));
        var result = service.recommend(1, "Matrix factorization", 3);
        assertEquals(1, result.ratingsRevision());
        assertEquals(1, result.modelRevision());
        assertEquals(2, result.latestRatingsRevision());
        assertTrue(result.staleModel());
        assertTrue(result.isStale());
        assertFalse(result.items().stream().anyMatch(item -> item.movie().id() == 40));
        assertTrue(result.items().stream().allMatch(result::isStale));
    }

    @Test
    void rankingMetadataWorksForStrategiesWithoutSharedEvidence() {
        var baseline = new BaselineRecommendationStrategy(0);
        var strategy = new RecommendationStrategy() {
            public String name() { return "Legacy"; }
            public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
                return baseline.recommend(snapshot, catalogue, userId, limit).stream()
                        .map(item -> new RecommendationItem(item.movie(), item.score(),
                                new RecommendationExplanation("Legacy score", List.of(), false))).toList();
            }
            public Ranking rank(RatingSnapshot snapshot, List<Movie> catalogue, int userId, int limit) {
                return new Ranking(0, recommend(snapshot, catalogue, userId, limit));
            }
        };
        var result = new RecommendationService(catalogue(), () -> training, List.of(strategy)).recommend(1, "Legacy", 3);
        assertEquals(0, result.modelRevision());
        assertTrue(result.staleModel());
        assertTrue(result.items().stream().allMatch(result::isStale));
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
