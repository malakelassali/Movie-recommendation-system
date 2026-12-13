package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.TrainingConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MatrixFactorizationStrategyTest {
    @Test
    void staleModelStillScoresCandidatesAndSkipsNewlyRatedMoviesBeforeLimiting() {
        var training = RatingSnapshot.from(1, List.of(
                new Rating(1, 1, 4), new Rating(2, 1, 2),
                new Rating(2, 2, 5), new Rating(2, 3, 3)));
        var model = MatrixFactorizationRecommender.fit(training, TrainingConfig.defaults());
        var catalogue = new FakeCatalogueService();
        var movies = catalogue.search("", "", 0, 20);
        var strategy = new MatrixFactorizationStrategy(() -> model);
        int top = strategy.recommend(training, movies, 1, 1).getFirst().movie().id();
        var current = new java.util.ArrayList<>(training.ratings());
        current.add(new Rating(1, top, 5));
        var snapshot = RatingSnapshot.from(2, current);
        var service = new RecommendationService(catalogue, () -> snapshot, List.of(strategy));

        var result = service.recommend(1, strategy.name(), 1);
        assertTrue(result.staleModel());
        assertEquals(1, result.modelRevision());
        assertEquals(2, result.ratingsRevision());
        assertEquals(1, result.items().size());
        var replacement = result.items().getFirst();
        assertNotEquals(top, replacement.movie().id());
        assertEquals(model.predict(1, replacement.movie().id()).orElseThrow(),
                replacement.score().predictedRating());
        assertNotEquals(top, strategy.recommend(snapshot, movies, 1, 1).getFirst().movie().id());
    }
}
