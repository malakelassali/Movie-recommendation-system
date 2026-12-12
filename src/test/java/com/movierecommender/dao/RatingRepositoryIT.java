package com.movierecommender.dao;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/* Seed: user 1 rated movies 1 (5 stars), 2 (3) and 3 (4); no user has rated movie 6 except users 4 and 5. */
class RatingRepositoryIT extends RepositoryTestBase {

    @Test
    void findAndCountReadSeededRatings() {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        assertEquals(Optional.of(5), ratings.find(1, 1));
        assertEquals(Optional.empty(), ratings.find(1, 4));
        assertEquals(3, ratings.countForUser(1));
        assertEquals(0, ratings.countForUser(999));
    }

    @Test
    void newRatingIsInsertedAndReported() throws SQLException {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        RatingChange change = ratings.upsert(1, 4, 4);

        assertEquals(new RatingChange(1, 4, 4, 1, 4), change);
        assertEquals(Optional.of(4), ratings.find(1, 4));
        assertEquals(4, scalar("SELECT COUNT(*) FROM ratings WHERE user_id = 1"));
    }

    @Test
    void changingARatingKeepsOneRowForThePair() throws SQLException {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        RatingChange change = ratings.upsert(1, 1, 2);

        assertEquals(2, change.stars());
        assertEquals(3, change.userRatingCount()); // unchanged: updated, not added
        assertEquals(Optional.of(2), ratings.find(1, 1));
        assertEquals(1, scalar("SELECT COUNT(*) FROM ratings WHERE user_id = 1 AND movie_id = 1"));
    }

    @Test
    void everyCommittedChangeBumpsRevisionAndCacheCounter() throws SQLException {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        RatingChange first = ratings.upsert(1, 4, 3);
        RatingChange second = ratings.upsert(1, 4, 5);

        assertEquals(1, first.ratingsRevision());
        assertEquals(2, second.ratingsRevision());
        assertEquals(2, scalar("SELECT ratings_revision FROM data_state"));
        assertEquals(2, scalar("SELECT changes_since_cache FROM data_state"));
    }

    @Test
    void ratingSurvivesANewDatabaseInstance() {
        new JdbcRatingRepository(database).upsert(2, 3, 5);

        Database restarted = new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password()));

        assertEquals(Optional.of(5), new JdbcRatingRepository(restarted).find(2, 3));
    }

    @Test
    void unknownUserOrMovieIsRejectedAndNothingIsWritten() throws SQLException {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        assertThrows(RepositoryException.class, () -> ratings.upsert(999, 1, 3));
        assertThrows(RepositoryException.class, () -> ratings.upsert(1, 999, 3));

        assertEquals(15, scalar("SELECT COUNT(*) FROM ratings"));
        assertEquals(0, scalar("SELECT ratings_revision FROM data_state"));
    }

    @Test
    void invalidStarsAreRejectedBeforeAnyWrite() throws SQLException {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        assertThrows(IllegalArgumentException.class, () -> ratings.upsert(1, 4, 0));
        assertThrows(IllegalArgumentException.class, () -> ratings.upsert(1, 4, 6));

        assertEquals(0, scalar("SELECT ratings_revision FROM data_state"));
        assertEquals(15, scalar("SELECT COUNT(*) FROM ratings"));
    }

    @Test
    void ratedAtIsStoredAsUtcFromTheClock() throws SQLException {
        Clock clock = Clock.fixed(Instant.parse("2025-01-02T03:04:05Z"), ZoneOffset.ofHours(5));

        new JdbcRatingRepository(database, clock).upsert(1, 4, 4);

        assertEquals("2025-01-02 03:04:05",
                text("SELECT DATE_FORMAT(rated_at, '%Y-%m-%d %H:%i:%s') FROM ratings WHERE user_id = 1 AND movie_id = 4"));
    }
}
