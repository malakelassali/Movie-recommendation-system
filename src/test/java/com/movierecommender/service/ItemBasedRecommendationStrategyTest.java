package com.movierecommender.service;

import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TinyMovieFixture;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
