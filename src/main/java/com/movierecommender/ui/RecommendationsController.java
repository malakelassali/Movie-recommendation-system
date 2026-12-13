package com.movierecommender.ui;

import com.movierecommender.domain.Movie;
import com.movierecommender.domain.User;
import com.movierecommender.service.MovieMedia;
import com.movierecommender.service.RecommendationItem;
import com.movierecommender.service.RecommendationResult;
import com.movierecommender.service.RecommendationService;
import com.movierecommender.service.MatrixFactorizationStrategy.ModelUnavailableException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;

// MVC controller: show recommendations and explanations.
public final class RecommendationsController {
    private final RecommendationService recommendations;
    private final ProfileSession session;
    private final Executor workers;
    private final Consumer<Movie> showDetails;
    private final Runnable chooseProfile;
    private final Function<Movie, CompletableFuture<Optional<MovieMedia>>> mediaSource;
    private final Map<String, Image> images = new LinkedHashMap<>();
    private long requestVersion;
    private boolean active;

    @FXML private ComboBox<String> recommendationMethod;
    @FXML private Label recommendationStatus;
    @FXML private Label recommendationContext;
    @FXML private FlowPane recommendationCards;
    @FXML private Button refreshRecommendationsButton;
    @FXML private VBox explanationPane;
    @FXML private Label explanationTitle;
    @FXML private Label explanationSummary;
    @FXML private VBox explanationFacts;

    public RecommendationsController(RecommendationService recommendations, ProfileSession session,
                                     Executor workers, Consumer<Movie> showDetails,
                                     Runnable chooseProfile,
                                     Function<Movie, CompletableFuture<Optional<MovieMedia>>> mediaSource) {
        this.recommendations = recommendations;
        this.session = session;
        this.workers = workers;
        this.showDetails = showDetails;
        this.chooseProfile = chooseProfile;
        this.mediaSource = mediaSource;
    }

    @FXML
    private void initialize() {
        recommendationMethod.getItems().setAll(recommendations.availableMethods());
        recommendationMethod.getSelectionModel().selectFirst();
        recommendationMethod.valueProperty().addListener((observable, previous, selected) -> refresh());
        // Observer: refresh when the shared profile changes.
        session.activeUserProperty().addListener((observable, previous, user) -> refresh());
        // Community scores can change after any profile saves a rating.
        session.lastSaveProperty().addListener((observable, previous, saved) -> refresh());
    }

    public void setActive(boolean visible) {
        active = visible;
        requestVersion++;
        if (visible) {
            refresh();
        }
    }

    @FXML
    private void selectProfile() {
        chooseProfile.run();
    }

    @FXML
    void refresh() {
        long version = ++requestVersion;
        if (!active) {
            return;
        }
        recommendationCards.getChildren().clear();
        explanationPane.setVisible(false);
        explanationPane.setManaged(false);
        User user = session.activeUser();
        if (user == null) {
            recommendationStatus.setText("Choose or create a profile to see recommendations.");
            recommendationContext.setText("");
            refreshRecommendationsButton.setDisable(true);
            return;
        }
        String method = recommendationMethod.getValue();
        recommendationContext.setText(user.displayName() + " · Movies you rated are excluded");
        recommendationStatus.setText("Finding movies…");
        refreshRecommendationsButton.setDisable(true);

        CompletableFuture.supplyAsync(
                () -> recommendations.recommend(user.id(), method, 12), workers
        ).whenComplete((result, error) -> Platform.runLater(() -> {
            if (!active || version != requestVersion || !user.equals(session.activeUser())) {
                return;
            }
            refreshRecommendationsButton.setDisable(false);
            if (error != null) {
                var cause = error.getCause() == null ? error : error.getCause();
                recommendationStatus.setText(cause instanceof ModelUnavailableException
                        ? cause.getMessage() : "Could not load recommendations. Use Refresh to retry.");
                return;
            }
            recommendationCards.getChildren().setAll(result.items().stream()
                    .map(item -> card(item, result)).toList());
            String status = result.items().isEmpty()
                    ? "No unseen recommendations available. Add community ratings in Profiles or try another profile."
                    : result.items().size() + " movies · Ratings snapshot " + result.ratingsRevision()
                            + (result.isStale() ? " · Based on older ratings" : "");
            if (result.staleModel() && result.method().equals("Matrix factorization")) {
                status += "\nModel trained on revision " + result.modelRevision()
                        + ". Ratings changed. Open Training to retrain.";
            }
            recommendationStatus.setText(status);
        }));
    }

    private VBox card(RecommendationItem item, RecommendationResult result) {
        Movie movie = item.movie();
        var poster = new ImageView();
        poster.setFitWidth(168);
        poster.setFitHeight(240);
        poster.setPreserveRatio(true);
        var imageStatus = new Label("Loading poster…");
        imageStatus.getStyleClass().add("poster-status");
        var artwork = new StackPane(poster, imageStatus);
        artwork.setMinSize(168, 242);
        artwork.setMaxSize(168, 242);
        artwork.getStyleClass().add("poster-frame");
        var details = new Button();
        details.setGraphic(artwork);
        details.getStyleClass().add("movie-card");
        details.setAccessibleText("Movie details for " + movie.title());
        details.setOnAction(event -> showDetails.accept(movie));
        var title = new Label(movie.title());
        title.setWrapText(true);
        title.getStyleClass().add("movie-title");
        var score = new Label(String.format(Locale.ROOT, "Estimated rating: %.2f / 5",
                item.score().predictedRating()));
        score.getStyleClass().add("estimated-score");
        var evidence = new Label(item.explanation().fallback()
                ? "Community-rating fallback" : result.method());
        if (result.isStale(item)) {
            evidence.setText(evidence.getText() + " · Based on older ratings");
        }
        evidence.setWrapText(true);
        evidence.getStyleClass().add("muted");
        var why = new Button("Why this movie?");
        why.setOnAction(event -> showExplanation(item, result));
        var card = new VBox(10, details, title, score, evidence, why);
        card.setPrefWidth(200);

        mediaSource.apply(movie).whenComplete((media, error) -> Platform.runLater(() -> {
            if (error != null || media.isEmpty() || media.get().posterUrl().isEmpty()) {
                imageStatus.setText("Poster unavailable");
                return;
            }
            String url = media.get().posterUrl().get().toString();
            Image image = images.computeIfAbsent(url, key -> new Image(key, true));
            if (images.size() > 40) {
                images.remove(images.keySet().iterator().next());
            }
            poster.setImage(image);
            imageStatus.textProperty().bind(Bindings.when(image.errorProperty())
                    .then("Image unavailable").otherwise("Loading poster…"));
            imageStatus.visibleProperty().bind(
                    image.progressProperty().lessThan(1).or(image.errorProperty()));
        }));
        return card;
    }

    private void showExplanation(RecommendationItem item, RecommendationResult result) {
        explanationTitle.setText("Why " + item.movie().title() + "?");
        explanationSummary.setText(item.explanation().summary());
        explanationFacts.getChildren().clear();
        for (String fact : item.explanation().facts()) {
            var label = new Label(fact);
            label.setWrapText(true);
            explanationFacts.getChildren().add(label);
        }
        item.explanation().evidence().ifPresent(evidence -> {
            for (var support : evidence.supportingContributions()) {
                var label = new Label("Positive support: " + support.sourceType().name().toLowerCase(Locale.ROOT)
                        + " #" + support.sourceId());
                explanationFacts.getChildren().add(label);
            }
        });
        long sourceRevision = item.explanation().evidence().map(evidence -> evidence.snapshotRevision())
                .orElse(result.ratingsRevision());
        var source = new Label(result.method() + " · Ratings snapshot " + sourceRevision
                + (result.isStale(item) ? " · Latest ratings " + result.latestRatingsRevision() : ""));
        source.getStyleClass().add("muted");
        explanationFacts.getChildren().add(source);
        explanationPane.setVisible(true);
        explanationPane.setManaged(true);
    }
}
