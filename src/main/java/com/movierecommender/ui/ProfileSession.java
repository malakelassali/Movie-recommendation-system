package com.movierecommender.ui;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.domain.User;

import java.util.HashMap;
import java.util.Map;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

/** Shared FX-thread state retained when navigating between screens. */
// Observer: screens listen for profile and rating changes.
public final class ProfileSession {
    private final ReadOnlyObjectWrapper<User> activeUser =
            new ReadOnlyObjectWrapper<>();

    private final ReadOnlyObjectWrapper<RatingChange> lastSave =
            new ReadOnlyObjectWrapper<>();

    private final Map<Integer, Long> revisions = new HashMap<>();

    public User activeUser() {
        return activeUser.get();
    }

    public ReadOnlyObjectProperty<User> activeUserProperty() {
        return activeUser.getReadOnlyProperty();
    }

    public void select(User user) {
        activeUser.set(user);
    }

    public ReadOnlyObjectProperty<RatingChange> lastSaveProperty() {
        return lastSave.getReadOnlyProperty();
    }

    public long latestRevision(int userId) {
        return revisions.getOrDefault(userId, -1L);
    }

    public void ratingSaved(RatingChange change) {
        if (change.ratingsRevision() > latestRevision(change.userId())) {
            revisions.put(
                    change.userId(),
                    change.ratingsRevision()
            );

            lastSave.set(change);
        }
    }
}