package com.movierecommender.ui;

import com.movierecommender.service.FakeCatalogueService;
import com.movierecommender.service.RecommendationService;
import com.movierecommender.service.RecommendationMethods;
import com.movierecommender.dao.Database;
import com.movierecommender.dao.JdbcMovieRepository;
import com.movierecommender.service.CatalogueService;
import com.movierecommender.service.JdbcCatalogueService;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import java.util.concurrent.atomic.AtomicReference;
import com.movierecommender.dao.DbConfig;
import com.movierecommender.dao.JdbcUserRepository;
import com.movierecommender.dao.JdbcRatingRepository;
import com.movierecommender.data.JdbcRatingSnapshotLoader;
import com.movierecommender.data.RatingSnapshotLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import com.movierecommender.service.InMemoryProfileRepository;
import com.movierecommender.service.RepositoryProfileService;
import com.movierecommender.service.TmdbPosterService;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Screen;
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
        String configuredPath = System.getProperty(DbConfig.PATH_PROPERTY);
        boolean demo = (configuredPath == null || configuredPath.isBlank())
                && Files.notExists(Path.of(DbConfig.DEFAULT_FILE));
        RepositoryProfileService profiles;
        RatingSnapshotLoader snapshots;
        CatalogueService catalogue;
        if (demo) {
            var store = new InMemoryProfileRepository();
            profiles = new RepositoryProfileService(store, store);
            snapshots = store;
            catalogue = new FakeCatalogueService();
        } else {
            var database = new Database(DbConfig.loadDefault());
            profiles = new RepositoryProfileService(
                    new JdbcUserRepository(database), new JdbcRatingRepository(database));
            snapshots = new JdbcRatingSnapshotLoader(database);
            catalogue = new JdbcCatalogueService(database, new JdbcMovieRepository(database));
        }

        var trainedModel = new AtomicReference<MatrixFactorizationRecommender>();
        var recommendations = new RecommendationService(catalogue, snapshots,
                RecommendationMethods.withTrainedModel(trainedModel::get));
        loader.setController(new ShellController(
                catalogue,
                posters,
                workers,
                profiles,
                recommendations,
                snapshots,
                trainedModel::set
        ));

        var scene = new Scene(loader.load(), 1280, 900);

        scene.getStylesheets().add(getClass().getResource(
                "/com/movierecommender/ui/application.css"
        ).toExternalForm());

        stage.setTitle(demo ? "Movie Room - session-only demo" : "Movie Room - MySQL");
        var workArea = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(940, workArea.getWidth()));
        stage.setMinHeight(Math.min(680, workArea.getHeight()));
        stage.setMaxWidth(workArea.getWidth());
        stage.setMaxHeight(workArea.getHeight());
        stage.setScene(scene);
        stage.show();

        // Fit the decorated window inside the desktop area above the taskbar.
        stage.setWidth(Math.min(stage.getWidth(), workArea.getWidth()));
        stage.setHeight(Math.min(stage.getHeight(), workArea.getHeight()));
        stage.setX(workArea.getMinX() + (workArea.getWidth() - stage.getWidth()) / 2);
        stage.setY(workArea.getMinY() + (workArea.getHeight() - stage.getHeight()) / 2);
        stage.setMaxWidth(Double.MAX_VALUE);
        stage.setMaxHeight(Double.MAX_VALUE);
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
