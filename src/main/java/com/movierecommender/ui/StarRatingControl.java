package com.movierecommender.ui;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;

/** Zero means no selection. User rating choices are 1 through 5. */
public final class StarRatingControl extends HBox {
    private final ReadOnlyIntegerWrapper value =
            new ReadOnlyIntegerWrapper();

    private final List<Button> stars = new ArrayList<>();

    public StarRatingControl() {
        setSpacing(4);

        for (int i = 1; i <= 5; i++) {
            int chosen = i;

            var button = new Button("☆");
            button.getStyleClass().add("rating-star");
            button.setAccessibleText(
                    "Rate " + i + " out of 5 stars"
            );

            button.setOnAction(event -> setValue(chosen));

            stars.add(button);
            getChildren().add(button);
        }

        value.addListener(
                (observable, previous, selected) -> refresh()
        );

        refresh();
    }

    public int getValue() {
        return value.get();
    }

    public ReadOnlyIntegerProperty valueProperty() {
        return value.getReadOnlyProperty();
    }

    public void setValue(int selected) {
        if (selected < 0 || selected > 5) {
            throw new IllegalArgumentException(
                    "Star selection must be from 0 through 5"
            );
        }

        value.set(selected);
    }

    private void refresh() {
        for (int i = 0; i < stars.size(); i++) {
            stars.get(i).setText(
                    i < value.get() ? "★" : "☆"
            );
        }

        setAccessibleText(value.get() == 0
                ? "No rating selected"
                : value.get() + " out of 5 stars");
    }
}
