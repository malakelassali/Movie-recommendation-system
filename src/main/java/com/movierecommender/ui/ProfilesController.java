package com.movierecommender.ui;

import com.movierecommender.domain.Movie;
import com.movierecommender.domain.User;
import com.movierecommender.service.CatalogueService;
import com.movierecommender.service.ProfileService;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

// MVC controller: handle profiles and first ratings.
public final class ProfilesController {
    private final ProfileService profiles;
    private final CatalogueService catalogue;
    private final ProfileSession session;
    private final Executor workers;

    private final BooleanProperty busy =
            new SimpleBooleanProperty(true);

    private final Map<Integer, MovieRatingEditor> editors =
            new HashMap<>();

    private List<Movie> candidates = List.of();

    private long countRequest;
    private boolean updatingProfiles;

    @FXML private ComboBox<User> profilePicker;
    @FXML private TextField profileName;
    @FXML private Button createProfileButton;
    @FXML private Label profileMessage;
    @FXML private Label progressLabel;
    @FXML private ProgressBar onboardingProgress;
    @FXML private FlowPane onboardingCards;
    @FXML private Label catalogueMessage;

    public ProfilesController(
            ProfileService profiles,
            CatalogueService catalogue,
            ProfileSession session,
            Executor workers
    ) {
        this.profiles = profiles;
        this.catalogue = catalogue;
        this.session = session;
        this.workers = workers;
    }

    @FXML
    private void initialize() {
        // Adapter: show a User as profile text.
        profilePicker.setConverter(new StringConverter<>() {
            @Override
            public String toString(User user) {
                return user == null
                        ? ""
                        : user.displayName() + " (#" + user.id() + ")";
            }

            @Override
            public User fromString(String text) {
                throw new UnsupportedOperationException(
                        "Select an existing profile"
                );
            }
        });

        profilePicker.disableProperty().bind(busy);
        profileName.disableProperty().bind(busy);
        createProfileButton.disableProperty().bind(busy);

        profilePicker.valueProperty().addListener(
                (observable, previous, user) -> {
                    if (!updatingProfiles) {
                        session.select(user);
                    }
                }
        );

        // Observer: react to profile changes.
        session.activeUserProperty().addListener(
                (observable, previous, user) -> selectProfile(user)
        );

        session.lastSaveProperty().addListener(
                (observable, previous, change) -> {
                    User active = session.activeUser();

                    if (active != null
                            && change.userId() == active.id()) {
                        countRequest++;
                        showCount(change.userRatingCount());

                        MovieRatingEditor editor =
                                editors.get(change.movieId());

                        if (editor != null) {
                            editor.applySavedRating(change);
                        }
                    }
                }
        );

        loadProfiles();
        loadCandidates();
        selectProfile(session.activeUser());
    }

    private void loadProfiles() {
        busy.set(true);
        profileMessage.setText("Loading profiles…");

        CompletableFuture.supplyAsync(profiles::profiles, workers)
                .whenComplete((users, error) -> Platform.runLater(() -> {
                    if (error == null) {
                        User previous = session.activeUser();
                        updatingProfiles = true;

                        try {
                            profilePicker.getItems().setAll(users);

                            User available = previous == null
                                    ? null
                                    : users.stream()
                                    .filter(user ->
                                            user.id() == previous.id())
                                    .findFirst()
                                    .orElse(null);

                            profilePicker.getSelectionModel()
                                    .select(available);
                        } finally {
                            updatingProfiles = false;
                        }

                        User selected = profilePicker.getValue();

                        if (Objects.equals(
                                selected,
                                session.activeUser()
                        )) {
                            selectProfile(selected);
                        } else {
                            session.select(selected);
                        }

                        profileMessage.setText(
                                "Development mode: profiles and ratings last for this session."
                        );
                    } else {
                        profileMessage.setText(
                                "Could not load profiles. Use Reload profiles to retry."
                        );
                    }

                    busy.set(false);
                }));
    }

    @FXML
    private void reloadProfiles() {
        if (!busy.get()) {
            loadProfiles();
        }
    }

    @FXML
    private void createProfile() {
        if (busy.get()) {
            return;
        }

        String name = profileName.getText().strip();

        if (name.isEmpty()) {
            profileMessage.setText("Enter a profile name.");
            return;
        }

        busy.set(true);
        profileMessage.setText("Creating profile…");

        CompletableFuture.supplyAsync(
                () -> profiles.createProfile(name),
                workers
        ).whenComplete((user, error) -> Platform.runLater(() -> {
            if (error == null) {
                profilePicker.getItems().add(user);
                profilePicker.getSelectionModel().select(user);

                profileName.clear();

                profileMessage.setText(
                        "Profile created. Ratings are stored for this session."
                );
            } else {
                profileMessage.setText(
                        "Could not create the profile. Try again."
                );
            }

            busy.set(false);
        }));
    }

    private void selectProfile(User user) {
        long request = ++countRequest;

        onboardingCards.getChildren().clear();
        editors.clear();
        onboardingProgress.setProgress(0);

        if (user == null) {
            progressLabel.setText(
                    "Create or select a profile to start rating."
            );
            return;
        }

        progressLabel.setText("Loading your progress…");

        CompletableFuture.supplyAsync(
                () -> profiles.ratingCount(user.id()),
                workers
        ).whenComplete((count, error) -> Platform.runLater(() -> {
            if (request == countRequest
                    && user.equals(session.activeUser())) {
                if (error == null) {
                    showCount(count);
                } else {
                    progressLabel.setText(
                            "Could not load your progress. Use Reload profiles to retry."
                    );
                }
            }
        }));

        renderCandidates();
    }

    private void showCount(int count) {
        onboardingProgress.setProgress(
                Math.min(1.0, count / 10.0)
        );

        progressLabel.setText(count >= 10
                ? "Onboarding complete · " + count + " movies rated"
                : count + " of 10 movies rated · "
                + (10 - count) + " to go");
    }

    @FXML
    private void reloadCandidates() {
        loadCandidates();
    }

    private void loadCandidates() {
        catalogueMessage.setText("Loading movies to rate…");

        CompletableFuture.supplyAsync(
                () -> catalogue.search("", "", 0, 24),
                workers
        ).whenComplete((movies, error) -> Platform.runLater(() -> {
            if (error == null) {
                candidates = movies;

                catalogueMessage.setText(movies.isEmpty()
                        ? "No movies are available to rate."
                        : "Rate movies you have seen.");

                renderCandidates();
            } else {
                catalogueMessage.setText(
                        "Could not load movies. Use Reload movies to retry."
                );
            }
        }));
    }

    private void renderCandidates() {
        onboardingCards.getChildren().clear();
        editors.clear();

        User user = session.activeUser();

        if (user == null) {
            return;
        }

        for (Movie movie : candidates) {
            var title = new Label(movie.title());
            title.getStyleClass().add("movie-title");
            title.setWrapText(true);

            var editor = new MovieRatingEditor(
                    movie,
                    user,
                    profiles,
                    workers,
                    session::ratingSaved
            );

            editors.put(movie.id(), editor);

            var card = new VBox(12, title, editor);
            card.getStyleClass().add("onboarding-card");
            card.setPrefWidth(280);

            onboardingCards.getChildren().add(card);
        }
    }
}
