package com.movierecommender.ui;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.domain.Movie;
import com.movierecommender.domain.User;
import com.movierecommender.service.ProfileService;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

public final class MovieRatingEditor extends VBox {
    private final StarRatingControl stars = new StarRatingControl();
    private final Label status = new Label("Loading your rating…");
    private final Button save = new Button("Save rating");
    private final Button retry = new Button("Retry loading");

    private final BooleanProperty busy = new SimpleBooleanProperty();
    private final BooleanProperty loaded = new SimpleBooleanProperty();
    private final IntegerProperty savedStars = new SimpleIntegerProperty();

    private final Movie movie;
    private final User user;
    private final ProfileService profiles;
    private final Executor workers;
    // Callback: notify the screen after a save.
    private final Consumer<RatingChange> onSaved;

    private long loadVersion;
    private long latestRevision = -1;
    private boolean saving;

    public MovieRatingEditor(
            Movie movie,
            User user,
            ProfileService profiles,
            Executor workers,
            Consumer<RatingChange> onSaved
    ) {
        this.movie = movie;
        this.user = user;
        this.profiles = profiles;
        this.workers = workers;
        this.onSaved = onSaved;

        setSpacing(8);

        status.setWrapText(true);
        status.getStyleClass().add("rating-status");
        status.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);

        stars.disableProperty().bind(
                busy.or(loaded.not())
        );

        save.disableProperty().bind(
                busy.or(loaded.not())
                        .or(stars.valueProperty().isEqualTo(0))
                        .or(stars.valueProperty().isEqualTo(savedStars))
        );

        save.getStyleClass().add("primary-button");

        retry.setVisible(false);
        retry.setManaged(false);

        retry.setOnAction(event -> loadRating());
        save.setOnAction(event -> saveRating());

        stars.valueProperty().addListener(
                (observable, previous, selected) -> {
                    if (!busy.get()) {
                        status.setText(
                                selected.intValue() == savedStars.get()
                                        ? "Rating is up to date."
                                        : "Unsaved rating"
                        );
                    }
                }
        );

        getChildren().addAll(stars, save, retry, status);
        loadRating();
    }

    private void loadRating() {
        long version = ++loadVersion;

        busy.set(true);
        loaded.set(false);

        status.setText("Loading your rating…");
        retry.setVisible(false);
        retry.setManaged(false);

        CompletableFuture.supplyAsync(
                () -> profiles.rating(user.id(), movie.id()),
                workers
        ).whenComplete((rating, error) -> Platform.runLater(() -> {
            if (version != loadVersion) {
                return;
            }

            if (error == null) {
                savedStars.set(rating.orElse(0));
                stars.setValue(savedStars.get());
                loaded.set(true);

                status.setText(savedStars.get() == 0
                        ? "Choose 1–5 stars."
                        : "Your saved rating: " + savedStars.get() + "/5");
            } else {
                status.setText("Could not load your rating. Try again.");
                retry.setVisible(true);
                retry.setManaged(true);
            }

            busy.set(false);
        }));
    }

    private void saveRating() {
        if (busy.get() || !loaded.get() || stars.getValue() == 0) {
            return;
        }

        int selected = stars.getValue();

        saving = true;
        busy.set(true);
        status.setText("Saving…");

        CompletableFuture.supplyAsync(
                () -> profiles.saveRating(
                        user.id(),
                        movie.id(),
                        selected
                ),
                workers
        ).whenComplete((change, error) -> Platform.runLater(() -> {
            saving = false;

            if (error == null) {
                if (change.ratingsRevision() >= latestRevision) {
                    latestRevision = change.ratingsRevision();
                    savedStars.set(change.stars());
                    stars.setValue(change.stars());

                    status.setText(
                            "Saved " + change.stars() + "/5."
                    );
                } else {
                    stars.setValue(savedStars.get());

                    status.setText(
                            "Showing your latest saved rating."
                    );
                }

                onSaved.accept(change);
            } else {
                status.setText(
                        "The save could not be confirmed. Try again."
                );
            }

            busy.set(false);
        }));
    }

    /** Refreshes this editor when another editor finishes saving. */
    public void applySavedRating(RatingChange change) {
        if (change.userId() != user.id()
                || change.movieId() != movie.id()
                || change.ratingsRevision() <= latestRevision) {
            return;
        }

        boolean dirty =
                loaded.get() && stars.getValue() != savedStars.get();

        latestRevision = change.ratingsRevision();
        savedStars.set(change.stars());

        if (!saving) {
            loadVersion++;
            loaded.set(true);

            if (!dirty) {
                stars.setValue(change.stars());
            }

            retry.setVisible(false);
            retry.setManaged(false);

            status.setText(stars.getValue() != savedStars.get()
                    ? "Unsaved rating"
                    : "Your saved rating: " + change.stars() + "/5");

            busy.set(false);
        }
    }
}