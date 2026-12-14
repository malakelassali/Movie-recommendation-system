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
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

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
                        + ". Ratings changed. See Training for progress or to retrain.";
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
        title.setMinHeight(54);
        title.setPrefHeight(54);
        title.setMaxHeight(54);
        title.setAlignment(javafx.geometry.Pos.TOP_LEFT);
        title.setTooltip(new Tooltip(movie.title()));
        var evidence = new Label(item.explanation().fallback()
                ? "Community-rating fallback" : result.method());
        if (result.isStale(item)) {
            evidence.setText(evidence.getText() + " · Based on older ratings");
        }
        evidence.setWrapText(true);
        evidence.getStyleClass().add("muted");
        evidence.setMinHeight(42);
        evidence.setPrefHeight(42);
        evidence.setMaxHeight(42);
        evidence.setAlignment(javafx.geometry.Pos.TOP_LEFT);
        var why = new Button("Why this movie?");
        why.setOnAction(event -> showExplanation(item, result));
        var card = new VBox(8, details, title, evidence, why,
                new Label("Estimated rating"), estimatedStars(item.score().predictedRating()));
        card.setPrefWidth(218);
        card.setMaxWidth(218);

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

    private HBox estimatedStars(double score) {
        var row = new HBox(4);
        row.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        row.setAccessibleText(String.format(Locale.ROOT, "Estimated rating %.2f out of 5", score));
        Tooltip.install(row, new Tooltip(row.getAccessibleText()));
        for (int index = 0; index < 5; index++) {
            var empty = new Text("★");
            empty.getStyleClass().add("estimated-star-empty");
            var foreground = new Text("★");
            foreground.getStyleClass().add("estimated-star-filled");
            var filled = new StackPane(foreground);
            double fraction = Math.clamp(score - index, 0, 1);
            var clip = new Rectangle();
            clip.widthProperty().bind(filled.widthProperty().multiply(fraction));
            clip.heightProperty().bind(filled.heightProperty());
            filled.setClip(clip);
            row.getChildren().add(new StackPane(empty, filled));
        }
        return row;
    }

    private void showExplanation(RecommendationItem item, RecommendationResult result) {
        var summary = new Label(item.explanation().summary());
        summary.setWrapText(true);
        var explanationFacts = new VBox(10, summary);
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
        source.setWrapText(true);
        var scroll = new ScrollPane(explanationFacts);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(300);
        var dialog = new Dialog<Void>();
        var owner = recommendationCards.getScene().getWindow();
        dialog.initOwner(owner);
        dialog.setTitle("Why this movie?");
        dialog.setHeaderText(item.movie().title());
        dialog.setResizable(true);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(Math.min(680, owner.getWidth() - 64));
        pane.setContent(scroll);
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.getStylesheets().add(getClass().getResource("application.css").toExternalForm());
        dialog.show();
    }
}
