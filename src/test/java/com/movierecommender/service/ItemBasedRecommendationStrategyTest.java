package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import com.movierecommender.domain.Rating;
import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TinyMovieFixture;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.ArrayList;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItemBasedRecommendationStrategyTest {
    @Test
    void itemAdaptersPreserveBothEngineVariants() {
        var training = TinyMovieFixture.training();
        var movies = TinyMovieFixture.MOVIE_IDS.stream()
                .map(id -> new Movie(id, "Movie " + id, OptionalInt.empty(), List.of())).toList();
        for (var metric : ItemSimilarityConfig.Metric.values()) {
            var similarities = new ItemSimilarityConfig(metric, 10, 2);
            var strategy = new ItemBasedRecommendationStrategy("Items", similarities, 2, 2);
            var expected = new ItemBasedRecommender(training, similarities, 2, 2)
                    .recommend(1, TinyMovieFixture.MOVIE_IDS, 3);
            assertEquals(expected, strategy.recommend(training, movies, 1, 3).stream()
                    .map(RecommendationItem::score).toList());
        }
    }

    @Test
    void sharedCachesKeepScoresAndEvidenceCurrentAfterARatingSave() {
        var training = TinyMovieFixture.training();
        var ratings = new ArrayList<>(training.ratings());
        ratings.add(new Rating(1, 40, 5));
        var latest = RatingSnapshot.from(2, ratings);
        var edited = new ArrayList<>(latest.ratings());
        edited.set(0, new Rating(1, 10, 1));
        var sameRevision = RatingSnapshot.from(2, edited);
        var movies = TinyMovieFixture.MOVIE_IDS.stream()
                .map(id -> new Movie(id, "Movie " + id, OptionalInt.empty(), List.of())).toList();
        var store = new ItemSimilarityStore();
        var strategies = new ArrayList<ItemBasedRecommendationStrategy>();
        for (var metric : ItemSimilarityConfig.Metric.values()) {
            strategies.add(new ItemBasedRecommendationStrategy(metric.name(),
                    new ItemSimilarityConfig(metric, 10, 2), 2, 2, store));
        }
        for (var snapshot : List.of(training, latest, sameRevision)) {
            for (int i = 0; i < strategies.size(); i++) {
                var metric = ItemSimilarityConfig.Metric.values()[i];
                var expected = new ItemBasedRecommender(snapshot, new ItemSimilarityConfig(metric, 10, 2), 2, 2)
                        .recommend(1, TinyMovieFixture.MOVIE_IDS, 3);
                var items = strategies.get(i).recommend(snapshot, movies, 1, 3);
                assertEquals(expected, items.stream().map(RecommendationItem::score).toList());
                assertTrue(items.stream().noneMatch(item -> snapshot.ratingsByUser(1).containsKey(item.movie().id())));
                assertTrue(items.stream().allMatch(item -> item.explanation().evidence().orElseThrow()
                        .snapshotRevision() == snapshot.revision()));
            }
        }
    }

    @Test
    void emptyRequestsAndInvalidArgumentsAreHandledBeforeBuilding() {
        var strategy = new ItemBasedRecommendationStrategy("Items",
                new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2), 2, 2);
        var training = TinyMovieFixture.training();
        assertTrue(strategy.recommend(training, List.of(), 1, 3).isEmpty());
        assertTrue(strategy.recommend(training, List.of(), 1, 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> strategy.recommend(training, List.of(), 0, 3));
        assertThrows(IllegalArgumentException.class, () -> strategy.recommend(training, List.of(), 1, -1));
    }
}
