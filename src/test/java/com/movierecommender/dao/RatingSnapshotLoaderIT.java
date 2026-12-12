package com.movierecommender.dao;

import com.movierecommender.data.RatingSnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RatingSnapshotLoaderIT extends RepositoryTestBase {

    @Test
    void loadsAllSeedRatingsWithRevisionZero() {
        RatingSnapshot snapshot = new JdbcRatingSnapshotLoader(database).load();

        assertEquals(0, snapshot.revision());
        assertEquals(15, snapshot.ratings().size());
        assertEquals(5.0, snapshot.ratingsByUser(1).get(1));
        assertEquals(3, snapshot.userRatingCount(1));
    }

    @Test
    void newRatingChangesRevisionAndContent() {
        new JdbcRatingRepository(database).upsert(1, 4, 2);

        RatingSnapshot snapshot = new JdbcRatingSnapshotLoader(database).load();

        assertEquals(1, snapshot.revision());
        assertEquals(16, snapshot.ratings().size());
        assertEquals(2.0, snapshot.ratingsByUser(1).get(4));
    }
}
