package com.movierecommender.dao;

import com.movierecommender.data.JdbcRatingSnapshotLoader;
import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.service.BaselineRecommendationStrategy;
import com.movierecommender.service.CatalogueService;
import com.movierecommender.service.MatrixFactorizationModelStore;
import com.movierecommender.service.RecommendationItem;
import com.movierecommender.service.RecommendationMethods;
import com.movierecommender.service.RecommendationService;
import com.movierecommender.service.RecommendationStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RecommendationEvidenceIT extends RepositoryTestBase {
    @Test
    void databaseSnapshotsSupplyEvidenceForEveryMethod() {
        var loader = new JdbcRatingSnapshotLoader(database);
        var methods = RecommendationMethods.defaults(new MatrixFactorizationModelStore(),
                new TrainingConfig(2, .02, .01, 3, 42, 2));
        var service = new RecommendationService(catalogue(), loader, methods);
        for (String method : service.availableMethods()) {
            var result = service.recommend(1, method, 6);
            assertFalse(result.items().isEmpty());
            assertFalse(result.isStale());
            for (var item : result.items()) {
                var evidence = item.explanation().evidence().orElseThrow();
                assertEquals(loader.load().revision(), evidence.snapshotRevision());
                assertEquals(item.score().predictedRating(), evidence.predictedRating().orElseThrow());
                assertFalse(loader.load().ratingsByUser(1).containsKey(item.movie().id()));
            }
        }
    }

    @Test
    void aDatabaseSaveDuringScoringIsExcludedFromTheResult() {
        var loader = new JdbcRatingSnapshotLoader(database);
        var baseline = new BaselineRecommendationStrategy(2);
        RecommendationStrategy racingSave = new RecommendationStrategy() {
            public String name() { return baseline.name(); }
            public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> movies, int userId, int limit) {
                var ranked = baseline.recommend(snapshot, movies, userId, limit);
                new JdbcRatingRepository(database).upsert(userId, 6, 4);
                return ranked;
            }
        };
        var result = new RecommendationService(catalogue(), loader, List.of(racingSave))
                .recommend(1, baseline.name(), 6);
        assertTrue(result.isStale());
        assertTrue(result.latestRatingsRevision() > result.ratingsRevision());
        assertFalse(result.items().stream().anyMatch(item -> item.movie().id() == 6));
        assertEquals(4, new JdbcRatingRepository(database).find(1, 6).orElseThrow());
    }

    private CatalogueService catalogue() {
        var movies = new JdbcMovieRepository(database).search("", Set.of(), 0, 100).items();
        return new CatalogueService() {
            public List<Movie> search(String title, String genre, int offset, int limit) {
                return movies.stream().skip(offset).limit(limit).toList();
            }
            public List<String> genres() { return List.of(); }
        };
    }
}
