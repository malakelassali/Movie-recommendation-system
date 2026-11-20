package com.movierecommender.ui;

import com.movierecommender.domain.Movie;
import com.movierecommender.service.CatalogueService;
import java.util.List;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

public final class ShellController {
    private static final int PAGE_SIZE = 8;
    private final CatalogueService catalogue;
    private int offset;
    @FXML private ToggleGroup navigation;
    @FXML private Label pageTitle;
    @FXML private Label pageDescription;
    @FXML private VBox cataloguePane;
    @FXML private VBox placeholderPane;
    @FXML private TextField searchField;
    @FXML private ComboBox<String> genreFilter;
    @FXML private FlowPane movieCards;
    @FXML private Label catalogueStatus;
    @FXML private Button previousButton;
    @FXML private Button nextButton;

    public ShellController(CatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    @FXML
    private void initialize() {
        genreFilter.getItems().add("All genres");
        genreFilter.getItems().addAll(catalogue.genres());
        genreFilter.getSelectionModel().selectFirst();
        navigation.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                navigation.selectToggle(previous);
                return;
            }
            showScreen(selected);
        });
        searchField.textProperty().addListener((observable, previous, value) -> resetSearch());
        genreFilter.valueProperty().addListener((observable, previous, value) -> resetSearch());
        showScreen(navigation.getSelectedToggle());
    }

    private void showScreen(Toggle selected) {
        String name = selected.getUserData().toString();
        pageTitle.setText(name);
        boolean browsing = name.equals("Catalogue");
        cataloguePane.setVisible(browsing);
        cataloguePane.setManaged(browsing);
        placeholderPane.setVisible(!browsing);
        placeholderPane.setManaged(!browsing);
        pageDescription.setText(switch (name) {
            case "Catalogue" -> "Explore the sample movie collection.";
            case "Profiles" -> "Create and select profiles here in the next development step.";
            case "Recommendations" -> "Personalized picks and recommendation explanations will appear here.";
            case "Training" -> "Model settings, training progress and loss charts will appear here.";
            case "Evaluation" -> "Algorithm comparisons and evaluation results will appear here.";
            default -> throw new IllegalArgumentException("Unknown screen " + name);
        });
        if (browsing) {
            refreshCatalogue();
        }
    }

    private void resetSearch() {
        offset = 0;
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

    private void refreshCatalogue() {
        String genre = genreFilter.getSelectionModel().getSelectedIndex() <= 0
                ? "" : genreFilter.getValue();
        List<Movie> results = catalogue.search(searchField.getText(), genre, offset, PAGE_SIZE + 1);
        List<Movie> page = results.stream().limit(PAGE_SIZE).toList();
        movieCards.getChildren().setAll(page.stream().map(this::movieCard).toList());
        previousButton.setDisable(offset == 0);
        nextButton.setDisable(results.size() <= PAGE_SIZE);
        catalogueStatus.setText(page.isEmpty() ? "No movies match your search."
                : "Showing " + (offset + 1) + "–" + (offset + page.size()) + " · Sample catalogue");
    }

    private VBox movieCard(Movie movie) {
        var year = new Label(movie.releaseYear().isPresent()
                ? Integer.toString(movie.releaseYear().getAsInt()) : "Year unavailable");
        year.getStyleClass().add("movie-year");
        var title = new Label(movie.title());
        title.getStyleClass().add("movie-title");
        title.setWrapText(true);
        var genres = new Label(String.join(" · ", movie.genres()));
        genres.setWrapText(true);
        genres.getStyleClass().add("movie-genres");
        var card = new VBox(10, year, title, genres);
        card.setPadding(new Insets(18));
        card.setPrefWidth(240);
        card.setMinHeight(140);
        card.getStyleClass().add("movie-card");
        return card;
    }
}
