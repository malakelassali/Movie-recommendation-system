package com.movierecommender.dao;

import com.movierecommender.data.JdbcRatingSnapshotLoader;
import com.movierecommender.service.RepositoryProfileService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProfilePersistenceIT extends RepositoryTestBase {
    private RepositoryProfileService openProfiles() {
        var connection = new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password()));
        return new RepositoryProfileService(new JdbcUserRepository(connection),
                new JdbcRatingRepository(connection));
    }

    @Test
    void reopenedProfileKeepsItsRatingAndEditingDoesNotIncreaseCount() {
        var first = openProfiles();
        var user = first.createProfile("Movie fan");
        var initial = first.saveRating(user.id(), 1, 3);
        var reopened = openProfiles();

        assertTrue(reopened.profiles().contains(user));
        assertEquals(3, reopened.rating(user.id(), 1).orElseThrow());
        assertEquals(1, reopened.ratingCount(user.id()));
        var edit = reopened.saveRating(user.id(), 1, 5);
        assertEquals(1, edit.userRatingCount());
        assertTrue(edit.ratingsRevision() > initial.ratingsRevision());

        var snapshot = new JdbcRatingSnapshotLoader(database).load();
        assertEquals(edit.ratingsRevision(), snapshot.revision());
        assertEquals(5.0, snapshot.ratingsByUser(user.id()).get(1).doubleValue());
        assertEquals(5, openProfiles().rating(user.id(), 1).orElseThrow());
    }

    @Test
    void emptyRatingsStillHaveASnapshotRevision() throws Exception {
        exec("DELETE FROM ratings");
        var snapshot = new JdbcRatingSnapshotLoader(database).load();
        assertTrue(snapshot.ratings().isEmpty());
        assertEquals(scalar("SELECT ratings_revision FROM data_state WHERE id = 1"), snapshot.revision());
    }
}
