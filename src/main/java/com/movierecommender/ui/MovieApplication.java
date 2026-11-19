package com.movierecommender.ui;

import com.movierecommender.service.FakeCatalogueService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Application composition point. Replace fake services here as integrations arrive. */
public final class MovieApplication extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        var catalogue = new FakeCatalogueService();
        var loader = new FXMLLoader(MovieApplication.class.getResource("/com/movierecommender/ui/shell.fxml"));
        loader.setController(new ShellController(catalogue));
        var scene = new Scene(loader.load(), 1100, 740);
        scene.getStylesheets().add(
                MovieApplication.class.getResource("/com/movierecommender/ui/application.css").toExternalForm());
        stage.setTitle("Movie Recommendation System");
        stage.setMinWidth(850);
        stage.setMinHeight(600);
        stage.setScene(scene);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
