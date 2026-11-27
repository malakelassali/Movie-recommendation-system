package com.movierecommender.ui;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.domain.User;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProfileSessionTest {
    @Test
    void ignoresSaveNotificationsThatArriveOutOfOrder() {
        var session = new ProfileSession();
        session.select(new User(1, "Douae"));

        var newer = new RatingChange(1, 2, 5, 12, 2);

        session.ratingSaved(newer);
        session.ratingSaved(
                new RatingChange(1, 1, 4, 11, 1)
        );

        assertEquals(newer, session.lastSaveProperty().get());
        assertEquals(12, session.latestRevision(1));
    }

    @Test
    void saveForAnotherUserDoesNotChangeActiveProfile() {
        var session = new ProfileSession();
        var user = new User(1, "Douae");

        session.select(user);

        session.ratingSaved(
                new RatingChange(2, 1, 4, 13, 1)
        );

        assertEquals(user, session.activeUser());
        assertEquals(13, session.latestRevision(2));
    }
}