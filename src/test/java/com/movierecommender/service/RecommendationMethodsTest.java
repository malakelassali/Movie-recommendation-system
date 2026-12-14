package com.movierecommender.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.movierecommender.domain.Movie;
import com.movierecommender.evaluation.AlgorithmConfig;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.PopularityBaseline;
import com.movierecommender.recommendation.ScoredMovie;
import com.movierecommender.recommendation.TinyMovieFixture;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.recommendation.UserBasedRecommender;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecommendationMethodsTest {
    private final List<Movie> movies = TinyMovieFixture.MOVIE_IDS.stream()
            .map(id -> new Movie(id, "Movie " + id, OptionalInt.empty(), List.of())).toList();

    @Test
    void appDefaultsProduceTheScoresFromTheSelectedReferenceSettings() throws Exception {
        var models = new MatrixFactorizationModelStore();
        var methods = RecommendationMethods.defaults(models);
        var reference = JsonParser.parseString(Files.readString(Path.of("evaluation/reference.json"))).getAsJsonObject();
        assertEquals(6, methods.size());
        assertEquals(6, reference.getAsJsonArray("results").size());
        for (var result : reference.getAsJsonArray("results")) {
            var method = AlgorithmConfig.Method.valueOf(result.getAsJsonObject().get("algorithm").getAsString());
            String name = switch (method) {
                case BASELINE -> "Community baseline";
                case USER_COSINE -> "User-based cosine";
                case USER_PEARSON -> "User-based Pearson";
                case ITEM_COSINE -> "Item-based cosine";
                case ITEM_PEARSON -> "Item-based Pearson";
                case MATRIX_FACTORIZATION -> "Matrix factorization";
            };
            var strategy = methods.stream().filter(value -> value.name().equals(name)).findFirst().orElseThrow();
            var selection = result.getAsJsonObject().getAsJsonObject("selection");
            for (int user : List.of(1, 999)) {
                var actual = strategy.recommend(TinyMovieFixture.training(), movies, user, 3);
                assertEquals(expected(method, selection, user), actual.stream().map(RecommendationItem::score).toList(), name);
            }
            if (method == AlgorithmConfig.Method.MATRIX_FACTORIZATION) {
                var expectedConfig = refitConfig(selection);
                assertEquals(expectedConfig, models.current().orElseThrow().config());
                assertEquals(expectedConfig.maxEpochs(), models.current().orElseThrow().completedEpochs());
            }
        }
    }

    @Test
    void forYouUsesTheReferenceBaselineBeforeTraining() {
        var methods = RecommendationMethods.withTrainedModel(() -> null);
        var baseline = methods.getFirst();
        var training = TinyMovieFixture.training();
        assertEquals("Community baseline", baseline.name());
        assertEquals(new PopularityBaseline(training, 0).recommend(1, TinyMovieFixture.MOVIE_IDS, 3),
                baseline.recommend(training, movies, 1, 3).stream().map(RecommendationItem::score).toList());
    }

    @Test
    void explicitTrainingSettingsAreStillRespected() {
        var config = new TrainingConfig(2, .02, .01, 4, 7, 2);
        var models = new MatrixFactorizationModelStore();
        var methods = RecommendationMethods.defaults(models, config);
        methods.stream().filter(value -> value.name().equals("Matrix factorization")).findFirst().orElseThrow()
                .recommend(TinyMovieFixture.training(), movies, 1, 3);
        assertEquals(config, models.current().orElseThrow().config());
        var baseline = methods.stream().filter(value -> value.name().equals("Community baseline")).findFirst().orElseThrow();
        assertEquals(new PopularityBaseline(TinyMovieFixture.training(), config.fallbackSmoothing())
                        .recommend(1, TinyMovieFixture.MOVIE_IDS, 3),
                baseline.recommend(TinyMovieFixture.training(), movies, 1, 3).stream().map(RecommendationItem::score).toList());
    }

    private List<ScoredMovie> expected(AlgorithmConfig.Method method, JsonObject selection, int user) {
        var snapshot = TinyMovieFixture.training();
        var config = selection.getAsJsonObject("config");
        var json = new Gson();
        return switch (method) {
            case BASELINE -> new PopularityBaseline(snapshot, config.get("smoothing").getAsDouble())
                    .recommend(user, TinyMovieFixture.MOVIE_IDS, 3);
            case USER_COSINE, USER_PEARSON -> {
                var settings = json.fromJson(config, AlgorithmConfig.UserBased.class);
                yield new UserBasedRecommender(snapshot, settings.metric(), settings.maxNeighbours(),
                        settings.minOverlap(), settings.smoothing()).recommend(user, TinyMovieFixture.MOVIE_IDS, 3);
            }
            case ITEM_COSINE, ITEM_PEARSON -> {
                var settings = json.fromJson(config, AlgorithmConfig.ItemBased.class);
                yield new ItemBasedRecommender(snapshot, settings.similarities(), settings.maxNeighbours(), settings.smoothing())
                        .recommend(user, TinyMovieFixture.MOVIE_IDS, 3);
            }
            case MATRIX_FACTORIZATION -> MatrixFactorizationRecommender.fit(snapshot, refitConfig(selection))
                    .recommend(user, TinyMovieFixture.MOVIE_IDS, 3);
        };
    }

    private TrainingConfig refitConfig(JsonObject selection) {
        var training = new Gson().fromJson(selection.getAsJsonObject("config").getAsJsonObject("training"), TrainingConfig.class);
        return new TrainingConfig(training.factors(), training.learningRate(), training.regularization(),
                selection.get("selectedEpochs").getAsInt(), training.seed(), training.fallbackSmoothing());
    }
}
