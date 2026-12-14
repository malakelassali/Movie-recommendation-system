package com.movierecommender.ui;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.domain.Movie;
import com.movierecommender.data.RatingSnapshotLoader;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.service.CatalogueService;
import com.movierecommender.service.MovieMedia;
import com.movierecommender.service.ProfileService;
import com.movierecommender.service.RecommendationService;
import com.movierecommender.service.TmdbPosterService;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.util.Duration;

// MVC controller: handle navigation and screen actions.
public final class ShellController {
    private static final int PAGE_SIZE = 6;

    private final CatalogueService catalogue;
    private final TmdbPosterService posters;
    private final Executor workers;
    private final ProfileService profiles;
    private final RecommendationService recommendations;
    private RecommendationsController recommendationsController;
    @FXML private StackPane recommendationsPane;
    @FXML private StackPane trainingPane;
    @FXML private StackPane evaluationPane;
    private final RatingSnapshotLoader snapshots;
    private final java.util.function.Consumer<MatrixFactorizationRecommender> publishModel;

    private final ProfileSession session = new ProfileSession();

    // Cache: reuse poster lookups and images.
    private final Map<Movie, CompletableFuture<Optional<MovieMedia>>>
            mediaCache = new LinkedHashMap<>();

    private final Map<String, Image> imageCache =
            new LinkedHashMap<>();

    // Debounce: wait for a pause in typing.
    private final PauseTransition searchDelay =
            new PauseTransition(Duration.millis(250));

    private int offset;
    private long requestVersion;
    private Movie featured;
    private long picksVersion;
    private boolean canFeaturePick = true;

    @FXML private VBox discoverPicks;
    @FXML private Label discoverPicksTitle;
    @FXML private FlowPane discoverPicksCards;

    @FXML private StackPane profilesPane;
    @FXML private Label activeProfileLabel;
    @FXML private ToggleGroup navigation;
    @FXML private ScrollPane cataloguePane;
    @FXML private VBox placeholderPane;
    @FXML private Label pageTitle;
    @FXML private Label pageDescription;
    @FXML private TextField searchField;
    @FXML private ComboBox<String> genreFilter;
    @FXML private FlowPane movieCards;
    @FXML private Label catalogueStatus;
    @FXML private Button previousButton;
    @FXML private Button nextButton;
    @FXML private StackPane hero;
    @FXML private ImageView heroImage;
    @FXML private Label heroTitle;
    @FXML private Label heroGenres;
    @FXML private Label heroOverview;
    @FXML private Label imageStatus;
    @FXML private Button detailsButton;

    // Dependency injection: receive the screen services.
    public ShellController(
            CatalogueService catalogue,
            TmdbPosterService posters,
            Executor workers,
            ProfileService profiles,
            RecommendationService recommendations,
            RatingSnapshotLoader snapshots,
            java.util.function.Consumer<MatrixFactorizationRecommender> publishModel
    ) {
        this.catalogue = catalogue;
        this.posters = posters;
        this.workers = workers;
        this.profiles = profiles;
        this.recommendations = recommendations;
        this.snapshots = snapshots;
        this.publishModel = publishModel;
    }

    @FXML
    private void initialize() {
        var recommendationLoader = new FXMLLoader(getClass().getResource(
                "/com/movierecommender/ui/recommendations.fxml"));
        recommendationsController = new RecommendationsController(
                recommendations, session, workers, this::openDetails,
                () -> navigation.getToggles().stream()
                        .filter(toggle -> toggle.getUserData().equals("Profiles"))
                        .findFirst().ifPresent(navigation::selectToggle),
                this::mediaFor);
        recommendationLoader.setController(recommendationsController);
        try {
            recommendationsPane.getChildren().setAll((Node) recommendationLoader.load());
        } catch (IOException error) {
            throw new IllegalStateException("Could not load recommendations", error);
        }
        var trainingLoader = new FXMLLoader(getClass().getResource(
                "/com/movierecommender/ui/training.fxml"));
        var trainingController = new TrainingController(snapshots, workers, model -> {
            publishModel.accept(model);
            recommendationsController.refresh();
        });
        trainingLoader.setController(trainingController);
        try {
            trainingPane.getChildren().setAll((Node) trainingLoader.load());
        } catch (IOException error) {
            throw new IllegalStateException("Could not load training", error);
        }

        evaluationPane.getChildren().setAll(new EvaluationView(workers));

        var profileLoader = new FXMLLoader(getClass().getResource(
                "/com/movierecommender/ui/profiles.fxml"
        ));

        profileLoader.setController(new ProfilesController(
                profiles,
                catalogue,
                session,
                workers
        ));

        try {
            profilesPane.getChildren().setAll(
                    (Node) profileLoader.load()
            );
        } catch (IOException error) {
            throw new IllegalStateException(
                    "Could not load the Profiles screen",
                    error
            );
        }

        session.activeUserProperty().addListener((observable, previous, user) -> {
            activeProfileLabel.setText(user == null ? "No profile selected" : user.displayName());
            refreshDiscoverPicks();
        });
        session.lastSaveProperty().addListener((observable, previous, change) -> {
            trainingController.trainAfterRating(change.ratingsRevision());
            refreshDiscoverPicks();
        });

        heroImage.fitWidthProperty().bind(hero.widthProperty());
        heroImage.fitHeightProperty().bind(hero.heightProperty());

        genreFilter.getItems().add("All genres");
        genreFilter.getSelectionModel().selectFirst();

        imageStatus.setText(posters == null
                ? "Set TMDB_READ_TOKEN in the launch terminal to enable real images."
                : "Images from TMDB");

        navigation.selectedToggleProperty().addListener(
                (observable, previous, selected) -> {
                    if (selected == null) {
                        navigation.selectToggle(previous);
                        return;
                    }

                    boolean browsing =
                            selected.getUserData().equals("Catalogue");

                    boolean selectingProfile =
                            selected.getUserData().equals("Profiles");

                    boolean recommending =
                            selected.getUserData().equals("Recommendations");
                    recommendationsPane.setVisible(recommending);
                    recommendationsPane.setManaged(recommending);
                    recommendationsController.setActive(recommending);

                    cataloguePane.setVisible(browsing);
                    cataloguePane.setManaged(browsing);

                    profilesPane.setVisible(selectingProfile);
                    profilesPane.setManaged(selectingProfile);

                    boolean training = selected.getUserData().equals("Training");
                    trainingPane.setVisible(training);
                    trainingPane.setManaged(training);

                    boolean evaluating = selected.getUserData().equals("Evaluation");
                    evaluationPane.setVisible(evaluating);
                    evaluationPane.setManaged(evaluating);

                    placeholderPane.setVisible(
                            !browsing && !selectingProfile && !recommending && !training && !evaluating
                    );

                    placeholderPane.setManaged(
                            !browsing && !selectingProfile && !recommending && !training && !evaluating
                    );

                    pageTitle.setText(
                            selected.getUserData().toString()
                    );

                    pageDescription.setText(
                            "This workflow will be connected in a later task."
                    );
                }
        );

        searchDelay.setOnFinished(
                event -> {
                    refreshCatalogue();
                    refreshDiscoverPicks();
                }
        );

        searchField.textProperty().addListener(
                (observable, previous, value) -> {
                    offset = 0;
                    requestVersion++;

                    previousButton.setDisable(true);
                    nextButton.setDisable(true);

                    if (!isUnfiltered()) {
                        hideDiscoverPicks();
                    }
                    searchDelay.playFromStart();
                }
        );

        genreFilter.valueProperty().addListener(
                (observable, previous, value) -> {
                    searchDelay.stop();
                    offset = 0;
                    refreshCatalogue();
                    refreshDiscoverPicks();
                }
        );

        CompletableFuture.supplyAsync(
                catalogue::genres,
                workers
        ).whenComplete((genres, error) -> Platform.runLater(() -> {
            if (error == null) {
                genreFilter.getItems().addAll(genres);
            }
        }));

        refreshCatalogue();
        refreshDiscoverPicks();
    }

    @FXML
    private void previousPage() {
        offset = Math.max(0, offset - PAGE_SIZE);
        refreshCatalogue();
    }

    @FXML
    private void nextPage() {
        offset += PAGE_SIZE;
        refreshCatalogue();
    }

    @FXML
    private void retrySearch() {
        refreshCatalogue();
        refreshDiscoverPicks();
    }

    private boolean isUnfiltered() {
        return searchField.getText().isBlank() && genreFilter.getSelectionModel().getSelectedIndex() <= 0;
    }

    private void hideDiscoverPicks() {
        picksVersion++;
        discoverPicks.setVisible(false);
        discoverPicks.setManaged(false);
    }

    private void refreshDiscoverPicks() {
        hideDiscoverPicks();
        if (!isUnfiltered()) {
            return;
        }
        long version = picksVersion;
        canFeaturePick = true;
        var user = session.activeUser();
        CompletableFuture.supplyAsync(() -> {
            if (user != null && recommendations.availableMethods().contains("User-based Pearson")) {
                var result = recommendations.recommend(user.id(), "User-based Pearson", PAGE_SIZE);
                var personalized = result.items().stream().anyMatch(item -> !item.explanation().fallback());
                if (personalized) {
                    return new DiscoverSelection("Recommended for you",
                            result.items().stream().map(item -> item.movie()).toList());
                }
            }
            return new DiscoverSelection("Top movies", recommendations.topMovies(PAGE_SIZE));
        }, workers).whenComplete((selection, error) -> Platform.runLater(() -> {
            if (version != picksVersion || error != null || selection.movies().isEmpty()) {
                return;
            }
            discoverPicksTitle.setText(selection.title());
            discoverPicksCards.getChildren().setAll(selection.movies().stream().map(this::movieCard).toList());
            discoverPicks.setManaged(true);
            discoverPicks.setVisible(true);
            if (canFeaturePick) {
                feature(selection.movies().getFirst());
            }
        }));
    }

    private record DiscoverSelection(String title, List<Movie> movies) {}

    private void refreshCatalogue() {
        long version = ++requestVersion;

        String query = searchField.getText();

        String genre =
                genreFilter.getSelectionModel().getSelectedIndex() <= 0
                        ? ""
                        : genreFilter.getValue();

        int requestedOffset = offset;

        previousButton.setDisable(true);
        nextButton.setDisable(true);

        movieCards.getChildren().clear();
        catalogueStatus.setText("Loading movies…");

        CompletableFuture.supplyAsync(
                () -> catalogue.search(
                        query,
                        genre,
                        requestedOffset,
                        PAGE_SIZE + 1
                ),
                workers
        ).whenComplete((results, error) -> Platform.runLater(() -> {
            // Ignore a response if a newer search has already started.
            if (version != requestVersion) {
                return;
            }

            if (error != null) {
                catalogueStatus.setText(
                        "Could not load movies. Use Refresh to retry."
                );
                return;
            }

            List<Movie> page = results.stream()
                    .limit(PAGE_SIZE)
                    .toList();

            movieCards.getChildren().setAll(
                    page.stream()
                            .map(this::movieCard)
                            .toList()
            );

            previousButton.setDisable(offset == 0);
            nextButton.setDisable(results.size() <= PAGE_SIZE);

            catalogueStatus.setText(page.isEmpty()
                    ? "No movies match. Try another title or genre."
                    : "Showing " + (offset + 1)
                    + "–" + (offset + page.size()));

            if (featured == null && !page.isEmpty()) {
                feature(page.getFirst());
            }
        }));
    }

    private Button movieCard(Movie movie) {
        var poster = new ImageView();
        poster.setFitWidth(168);
        poster.setFitHeight(242);

        var status = new Label("Loading poster…");
        status.getStyleClass().add("poster-status");

        var artwork = new StackPane(poster, status);
        artwork.getStyleClass().add("poster-frame");
        artwork.setMinSize(168, 242);
        artwork.setMaxSize(168, 242);

        var title = new Label(movie.title());
        title.setWrapText(true);
        title.setMaxWidth(168);
        title.getStyleClass().add("movie-title");

        var genres = new Label(
                year(movie) + " · "
                        + String.join(" / ", movie.genres())
        );

        genres.setWrapText(true);
        genres.setMaxWidth(168);
        genres.getStyleClass().add("movie-meta");

        var button = new Button();

        button.setGraphic(
                new VBox(9, artwork, title, genres)
        );

        button.getStyleClass().add("movie-card");

        button.setAccessibleText(
                "Show details for " + movie.title()
        );

        button.setOnAction(event -> {
            canFeaturePick = false;
            feature(movie);
            openDetails(movie);
        });

        mediaFor(movie).whenComplete(
                (media, error) -> Platform.runLater(() -> {
                    if (error != null) {
                        status.setText(
                                "Image service unavailable"
                        );
                    } else if (media.isPresent()
                            && media.get().posterUrl().isPresent()) {
                        displayImage(
                                poster,
                                status,
                                media.get().posterUrl().get()
                        );
                    } else {
                        status.setText("Poster unavailable");
                    }
                })
        );

        return button;
    }

    private CompletableFuture<Optional<MovieMedia>> mediaFor(
            Movie movie
    ) {
        if (posters == null) {
            return CompletableFuture.completedFuture(
                    Optional.empty()
            );
        }

        var existing = mediaCache.get(movie);

        if (existing != null) {
            return existing;
        }

        var request = posters.find(movie);
        mediaCache.put(movie, request);

        if (mediaCache.size() > 100) {
            mediaCache.remove(
                    mediaCache.keySet().iterator().next()
            );
        }

        request.whenComplete((media, error) -> {
            if (error != null) {
                Platform.runLater(
                        () -> mediaCache.remove(movie, request)
                );
            }
        });

        return request;
    }

    private void feature(Movie movie) {
        featured = movie;

        detailsButton.setDisable(false);

        heroTitle.setText(movie.title());

        heroGenres.setText(
                year(movie) + " · "
                        + String.join(" · ", movie.genres())
        );

        heroOverview.setText("Loading movie information…");
        heroImage.setImage(null);

        mediaFor(movie).whenComplete(
                (media, error) -> Platform.runLater(() -> {
                    // A previous selection must not replace the latest one.
                    if (!movie.equals(featured)) {
                        return;
                    }

                    if (error != null || media.isEmpty()) {
                        heroOverview.setText(error == null
                                ? "Movie details are available from the catalogue. TMDB images are unavailable."
                                : "TMDB is unavailable. You can continue browsing.");
                        return;
                    }

                    MovieMedia details = media.get();

                    heroOverview.setText(
                            details.overview().isBlank()
                                    ? "No synopsis is available."
                                    : details.overview()
                    );

                    details.backdropUrl().ifPresent(
                            url -> displayImage(
                                    heroImage,
                                    null,
                                    url
                            )
                    );
                })
        );
    }

    @FXML
    private void showFeaturedDetails() {
        if (featured != null) {
            openDetails(featured);
        }
    }

    private void openDetails(Movie movie) {
        var description = new Label("Loading synopsis…");
        description.setWrapText(true);
        description.setMaxWidth(Double.MAX_VALUE);

        var genres = new Label(
                year(movie) + " · "
                        + String.join(" · ", movie.genres())
        );

        genres.setWrapText(true);

        var body = new VBox(18, genres, description);

        var user = session.activeUser();
        MovieRatingEditor ratingEditor = null;

        if (user == null) {
            var prompt = new Label(
                    "Select a profile on the Profiles screen to rate this movie."
            );

            prompt.setWrapText(true);
            body.getChildren().add(prompt);
        } else {
            var ratingLabel = new Label(
                    "Your rating · " + user.displayName()
            );

            ratingEditor = new MovieRatingEditor(
                    movie,
                    user,
                    profiles,
                    workers,
                    session::ratingSaved
            );

            body.getChildren().addAll(
                    ratingLabel,
                    ratingEditor
            );
        }

        var dialog = new Dialog<Void>();

        dialog.initOwner(hero.getScene().getWindow());
        dialog.setTitle("Movie details");
        dialog.setHeaderText(movie.title());

        dialog.setResizable(true);
        dialog.getDialogPane().setPrefWidth(Math.min(720, dialog.getOwner().getWidth() - 64));
        dialog.getDialogPane().setContent(body);

        dialog.getDialogPane().getButtonTypes().add(
                ButtonType.CLOSE
        );

        dialog.getDialogPane().getStylesheets().add(
                getClass().getResource(
                        "/com/movierecommender/ui/application.css"
                ).toExternalForm()
        );

        if (ratingEditor != null) {
            MovieRatingEditor editor = ratingEditor;

            ChangeListener<RatingChange> listener =
                    (observable, previous, change) ->
                            editor.applySavedRating(change);

            session.lastSaveProperty().addListener(listener);

            dialog.setOnHidden(event ->
                    session.lastSaveProperty()
                            .removeListener(listener)
            );
        }

        dialog.show();

        mediaFor(movie).whenComplete(
                (media, error) -> Platform.runLater(() -> {
                    if (!dialog.isShowing()) {
                        return;
                    }

                    description.setText(error != null
                            ? "Movie information could not be loaded."
                            : media.map(MovieMedia::overview)
                            .filter(text -> !text.isBlank())
                            .orElse(
                                    "No synopsis is available for this movie."
                            ));
                })
        );
    }

    private void displayImage(
            ImageView view,
            Label status,
            URI uri
    ) {
        String url = uri.toString();

        Image image = imageCache.computeIfAbsent(
                url,
                key -> new Image(key, true)
        );

        if (imageCache.size() > 40) {
            imageCache.remove(
                    imageCache.keySet().iterator().next()
            );
        }

        view.setImage(image);
        view.setPreserveRatio(false);

        view.viewportProperty().unbind();

        // Crop to fill the available space without stretching the image.
        view.viewportProperty().bind(
                Bindings.createObjectBinding(() -> {
                            double width = image.getWidth();
                            double height = image.getHeight();

                            if (width <= 0
                                    || height <= 0
                                    || view.getFitHeight() <= 0
                                    || view.getFitWidth() <= 0) {
                                return null;
                            }

                            double ratio =
                                    view.getFitWidth() / view.getFitHeight();

                            double cropWidth =
                                    Math.min(width, height * ratio);

                            double cropHeight = cropWidth / ratio;

                            return new Rectangle2D(
                                    (width - cropWidth) / 2,
                                    (height - cropHeight) / 2,
                                    cropWidth,
                                    cropHeight
                            );
                        },
                        image.widthProperty(),
                        image.heightProperty(),
                        view.fitWidthProperty(),
                        view.fitHeightProperty()
                )
        );

        if (status != null) {
            status.textProperty().bind(
                    Bindings.when(image.errorProperty())
                            .then("Image unavailable")
                            .otherwise("Loading poster…")
            );

            status.visibleProperty().bind(
                    image.progressProperty()
                            .lessThan(1)
                            .or(image.errorProperty())
            );
        }
    }

    private static String year(Movie movie) {
        return movie.releaseYear().isPresent()
                ? Integer.toString(
                movie.releaseYear().getAsInt()
        )
                : "Year unknown";
    }
}