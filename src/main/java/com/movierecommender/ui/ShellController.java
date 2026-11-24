package com.movierecommender.ui;

import com.movierecommender.domain.Movie;
import com.movierecommender.service.CatalogueService;
import com.movierecommender.service.MovieMedia;
import com.movierecommender.service.TmdbPosterService;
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
import javafx.fxml.FXML;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.util.Duration;

public final class ShellController {
    private static final int PAGE_SIZE = 6;
    private final CatalogueService catalogue;
    private final TmdbPosterService posters;
    private final Executor workers;
    private final Map<Movie, CompletableFuture<Optional<MovieMedia>>> mediaCache =
            new LinkedHashMap<>();
    private final Map<String, Image> imageCache = new LinkedHashMap<>();
    private final PauseTransition searchDelay = new PauseTransition(Duration.millis(250));
    private int offset;
    private long requestVersion;
    private Movie featured;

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

    public ShellController(CatalogueService catalogue, TmdbPosterService posters,
                           Executor workers) {
        this.catalogue = catalogue;
        this.posters = posters;
        this.workers = workers;
    }

    @FXML
    private void initialize() {
        heroImage.fitWidthProperty().bind(hero.widthProperty());
        heroImage.fitHeightProperty().bind(hero.heightProperty());
        genreFilter.getItems().add("All genres");
        genreFilter.getSelectionModel().selectFirst();
        imageStatus.setText(posters == null
                ? "Set TMDB_READ_TOKEN in the launch terminal to enable real images."
                : "Sample catalogue · Images from TMDB");

        navigation.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected == null) {
                navigation.selectToggle(old);
                return;
            }
            boolean browsing = selected.getUserData().equals("Catalogue");
            cataloguePane.setVisible(browsing);
            cataloguePane.setManaged(browsing);
            placeholderPane.setVisible(!browsing);
            placeholderPane.setManaged(!browsing);
            pageTitle.setText(selected.getUserData().toString());
            pageDescription.setText("This workflow will be connected in a later task.");
        });

        searchDelay.setOnFinished(event -> refreshCatalogue());
        searchField.textProperty().addListener((obs, old, value) -> {
            offset = 0;
            requestVersion++;
            previousButton.setDisable(true);
            nextButton.setDisable(true);
            searchDelay.playFromStart();
        });
        genreFilter.valueProperty().addListener((obs, old, value) -> {
            searchDelay.stop();
            offset = 0;
            refreshCatalogue();
        });

        CompletableFuture.supplyAsync(catalogue::genres, workers)
                .whenComplete((genres, error) -> Platform.runLater(() -> {
                    if (error == null) {
                        genreFilter.getItems().addAll(genres);
                    }
                }));
        refreshCatalogue();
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
    }

    private void refreshCatalogue() {
        long version = ++requestVersion;
        String query = searchField.getText();
        String genre = genreFilter.getSelectionModel().getSelectedIndex() <= 0
                ? "" : genreFilter.getValue();
        int requestedOffset = offset;
        previousButton.setDisable(true);
        nextButton.setDisable(true);
        movieCards.getChildren().clear();
        catalogueStatus.setText("Loading movies…");

        CompletableFuture.supplyAsync(
                () -> catalogue.search(query, genre, requestedOffset, PAGE_SIZE + 1),
                workers
        ).whenComplete((results, error) -> Platform.runLater(() -> {
            if (version != requestVersion) {
                return;
            }
            if (error != null) {
                catalogueStatus.setText("Could not load movies. Use Refresh to retry.");
                return;
            }

            List<Movie> page = results.stream().limit(PAGE_SIZE).toList();
            movieCards.getChildren().setAll(page.stream().map(this::movieCard).toList());
            previousButton.setDisable(offset == 0);
            nextButton.setDisable(results.size() <= PAGE_SIZE);
            catalogueStatus.setText(page.isEmpty()
                    ? "No movies match. Try another title or genre."
                    : "Showing " + (offset + 1) + "–" + (offset + page.size()));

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
        var genres = new Label(year(movie) + " · " + String.join(" / ", movie.genres()));
        genres.setWrapText(true);
        genres.setMaxWidth(168);
        genres.getStyleClass().add("movie-meta");

        var button = new Button();
        button.setGraphic(new VBox(9, artwork, title, genres));
        button.getStyleClass().add("movie-card");
        button.setAccessibleText("Show details for " + movie.title());
        button.setOnAction(event -> {
            feature(movie);
            openDetails(movie);
        });

        mediaFor(movie).whenComplete((media, error) -> Platform.runLater(() -> {
            if (error != null) {
                status.setText("Image service unavailable");
            } else if (media.isPresent() && media.get().posterUrl().isPresent()) {
                displayImage(poster, status, media.get().posterUrl().get());
            } else {
                status.setText("Poster unavailable");
            }
        }));
        return button;
    }

    private CompletableFuture<Optional<MovieMedia>> mediaFor(Movie movie) {
        if (posters == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        var existing = mediaCache.get(movie);
        if (existing != null) {
            return existing;
        }
        var request = posters.find(movie);
        mediaCache.put(movie, request);
        if (mediaCache.size() > 100) {
            mediaCache.remove(mediaCache.keySet().iterator().next());
        }
        request.whenComplete((media, error) -> {
            if (error != null) {
                Platform.runLater(() -> mediaCache.remove(movie, request));
            }
        });
        return request;
    }

    private void feature(Movie movie) {
        featured = movie;
        detailsButton.setDisable(false);
        heroTitle.setText(movie.title());
        heroGenres.setText(year(movie) + " · " + String.join(" · ", movie.genres()));
        heroOverview.setText("Loading movie information…");
        heroImage.setImage(null);

        mediaFor(movie).whenComplete((media, error) -> Platform.runLater(() -> {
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
            heroOverview.setText(details.overview().isBlank()
                    ? "No synopsis is available." : details.overview());
            details.backdropUrl().ifPresent(url -> displayImage(heroImage, null, url));
        }));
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
        description.setMaxWidth(500);
        var genres = new Label(year(movie) + " · " + String.join(" · ", movie.genres()));
        genres.setWrapText(true);
        var body = new VBox(18, genres, description);

        var dialog = new Dialog<Void>();
        dialog.initOwner(hero.getScene().getWindow());
        dialog.setTitle("Movie details");
        dialog.setHeaderText(movie.title());
        dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().add(
                getClass().getResource("/com/movierecommender/ui/application.css")
                        .toExternalForm());
        dialog.show();

        mediaFor(movie).whenComplete((media, error) -> Platform.runLater(() -> {
            if (!dialog.isShowing()) {
                return;
            }
            description.setText(error != null ? "Movie information could not be loaded."
                    : media.map(MovieMedia::overview).filter(text -> !text.isBlank())
                            .orElse("No synopsis is available for this movie."));
        }));
    }

    private void displayImage(ImageView view, Label status, URI uri) {
        String url = uri.toString();
        Image image = imageCache.computeIfAbsent(url, key -> new Image(key, true));
        if (imageCache.size() > 40) {
            imageCache.remove(imageCache.keySet().iterator().next());
        }
        view.setImage(image);
        view.setPreserveRatio(false);
        view.viewportProperty().unbind();
        view.viewportProperty().bind(Bindings.createObjectBinding(() -> {
            double width = image.getWidth();
            double height = image.getHeight();
            if (width <= 0 || height <= 0 || view.getFitHeight() <= 0
                    || view.getFitWidth() <= 0) {
                return null;
            }
            double ratio = view.getFitWidth() / view.getFitHeight();
            double cropWidth = Math.min(width, height * ratio);
            double cropHeight = cropWidth / ratio;
            return new Rectangle2D((width - cropWidth) / 2,
                    (height - cropHeight) / 2, cropWidth, cropHeight);
        }, image.widthProperty(), image.heightProperty(),
                view.fitWidthProperty(), view.fitHeightProperty()));

        if (status != null) {
            status.textProperty().bind(Bindings.when(image.errorProperty())
                    .then("Image unavailable").otherwise("Loading poster…"));
            status.visibleProperty().bind(
                    image.progressProperty().lessThan(1).or(image.errorProperty()));
        }
    }

    private static String year(Movie movie) {
        return movie.releaseYear().isPresent()
                ? Integer.toString(movie.releaseYear().getAsInt()) : "Year unknown";
    }
}
