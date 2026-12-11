package com.movierecommender.ui;

import com.movierecommender.service.FakeCatalogueService;
import com.movierecommender.service.RecommendationService;
import com.movierecommender.service.BaselineRecommendationStrategy;
import com.movierecommender.service.UserBasedRecommendationStrategy;
import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;
import java.util.List;
import com.movierecommender.service.InMemoryProfileRepository;
import com.movierecommender.service.RepositoryProfileService;
import com.movierecommender.service.TmdbPosterService;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class MovieApplication extends Application {
    private final ExecutorService workers =
            Executors.newFixedThreadPool(2);

    private TmdbPosterService posters;

    @Override
    public void start(Stage stage) throws Exception {
        String token = System.getenv("TMDB_READ_TOKEN");

        if (token != null && !token.isBlank()) {
            posters = new TmdbPosterService(token);
        }

        var loader = new FXMLLoader(getClass().getResource(
                "/com/movierecommender/ui/shell.fxml"
        ));

        // Dependency injection: wire services into controllers.
        var profileStore = new InMemoryProfileRepository();

        var profiles = new RepositoryProfileService(
                profileStore,
                profileStore
        );

        var catalogue = new FakeCatalogueService();
        var recommendations = new RecommendationService(catalogue, profileStore,
                List.of(
                        new BaselineRecommendationStrategy(10.0),
                        new UserBasedRecommendationStrategy("User-based cosine",
                                new CosineSimilarity(), 20, 2, 10.0),
                        new UserBasedRecommendationStrategy("User-based Pearson",
                                new PearsonSimilarity(), 20, 2, 10.0)));
        loader.setController(new ShellController(
                catalogue,
                posters,
                workers,
                profiles,
                recommendations
        ));

        var scene = new Scene(loader.load(), 1280, 900);

        scene.getStylesheets().add(getClass().getResource(
                "/com/movierecommender/ui/application.css"
        ).toExternalForm());

        stage.setTitle("Movie Room");
        stage.setMinWidth(940);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() {
        workers.shutdownNow();

        if (posters != null) {
            posters.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}