package com.movierecommender.dao;

import com.movierecommender.dao.MovieStatisticsRepository.CoRatedPair;
import com.movierecommender.dao.MovieStatisticsRepository.MovieStats;
import com.movierecommender.dao.MovieStatisticsRepository.PopularMovie;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Seed ratings (user: movie=stars), hand-calculated expectations below:
 *  u1: 1=5 2=3 3=4     u2: 1=4 2=2 4=5     u3: 2=5 3=1 5=4     u4: 1=2 4=4 6=3     u5: 3=5 5=3 6=4
 *  movie 1: 5,4,2 -> 3 ratings, avg 11/3     movie 2: 3,2,5 -> 3, avg 10/3     movie 3: 4,1,5 -> 3, avg 10/3
 *  movie 4: 5,4   -> 2, avg 4.5              movie 5: 4,3   -> 2, avg 3.5      movie 6: 3,4   -> 2, avg 3.5
 */
class MovieStatisticsRepositoryIT extends RepositoryTestBase {

    private static final double TOLERANCE = 1e-3;

    private MovieStatisticsRepository stats() {
        return new JdbcMovieStatisticsRepository(database);
    }

    private static void assertStats(MovieStats actual, int count, double average) {
        assertEquals(count, actual.ratingCount());
        assertTrue(Math.abs(average - actual.averageRating()) < TOLERANCE,
                "expected average " + average + " but was " + actual.averageRating());
    }

    private static List<Integer> ids(List<PopularMovie> movies) {
        return movies.stream().map(m -> m.movie().id()).toList();
    }

    @Test
    void countsAndAveragesMatchHandCalculations() {
        Revisioned<Map<Integer, MovieStats>> result = stats().statsFor(List.of(1, 2, 3, 4, 5, 6));

        assertEquals(0, result.ratingsRevision());
        assertEquals(6, result.value().size());
        assertStats(result.value().get(1), 3, 11.0 / 3);
        assertStats(result.value().get(2), 3, 10.0 / 3);
        assertStats(result.value().get(3), 3, 10.0 / 3);
        assertStats(result.value().get(4), 2, 4.5);
        assertStats(result.value().get(5), 2, 3.5);
        assertStats(result.value().get(6), 2, 3.5);
    }

    @Test
    void unratedAndUnknownMoviesAreAbsentAndEmptyInputWorks() throws SQLException {
        exec("INSERT INTO movies (movie_id, title) VALUES (7, 'Nobody Rated Me')");

        assertEquals(Map.of(), stats().statsFor(List.of(7, 999)).value());
        Revisioned<Map<Integer, MovieStats>> empty = stats().statsFor(List.of());
        assertEquals(Map.of(), empty.value());
        assertEquals(0, empty.ratingsRevision());
    }

    @Test
    void statisticsFollowRatingChangesAndCarryTheMatchingRevision() {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);

        ratings.upsert(1, 4, 5);                       // new rating for movie 4 -> 5,4,5
        Revisioned<Map<Integer, MovieStats>> afterNew = stats().statsFor(List.of(4));
        assertEquals(1, afterNew.ratingsRevision());
        assertStats(afterNew.value().get(4), 3, 14.0 / 3);

        ratings.upsert(1, 1, 1);                       // changed rating for movie 1 -> 1,4,2
        Revisioned<Map<Integer, MovieStats>> afterChange = stats().statsFor(List.of(1));
        assertEquals(2, afterChange.ratingsRevision());
        assertStats(afterChange.value().get(1), 3, 7.0 / 3);
    }

    @Test
    void popularCandidatesSkipWhatTheUserAlreadyRated() {
        Revisioned<List<PopularMovie>> result = stats().popularCandidates(1, 10);

        assertEquals(List.of(4, 5, 6), ids(result.value())); // user 1 rated 1, 2, 3; movie 4 has the best average
        PopularMovie first = result.value().get(0);
        assertEquals("Delta Force", first.movie().title());
        assertEquals(List.of("Action", "Drama"), first.movie().genres());
        assertEquals(2, first.ratingCount());
        assertTrue(Math.abs(4.5 - first.averageRating()) < TOLERANCE);
        assertEquals(List.of(4, 5), ids(stats().popularCandidates(1, 2).value()));
    }

    @Test
    void popularCandidatesOrderByCountThenAverageThenId() {
        // user 999 has rated nothing: 1 (3, 3.67) then 2 and 3 (3, 3.33; tie -> lower id) then 4 (2, 4.5), 5 and 6 (2, 3.5)
        assertEquals(List.of(1, 2, 3, 4, 5, 6), ids(stats().popularCandidates(999, 10).value()));
    }

    @Test
    void coRatedWithOneMovieMatchesHandCalculation() {
        // movie 1 shares users with: movie 2 (u1, u2), movie 4 (u2, u4), movie 3 (u1), movie 6 (u4)
        assertEquals(List.of(new CoRatedPair(1, 2, 2), new CoRatedPair(1, 4, 2),
                        new CoRatedPair(1, 3, 1), new CoRatedPair(1, 6, 1)),
                stats().coRatedWith(1, 1, 10).value());
        assertEquals(List.of(new CoRatedPair(1, 2, 2), new CoRatedPair(1, 4, 2)),
                stats().coRatedWith(1, 2, 10).value());
        assertEquals(List.of(new CoRatedPair(1, 2, 2)), stats().coRatedWith(1, 1, 1).value());
        assertEquals(List.of(), stats().coRatedWith(999, 1, 10).value());
    }

    @Test
    void allCoRatedPairsMatchHandCalculation() {
        List<CoRatedPair> overlapTwo = List.of(new CoRatedPair(1, 2, 2), new CoRatedPair(1, 4, 2),
                new CoRatedPair(2, 3, 2), new CoRatedPair(3, 5, 2));

        assertEquals(overlapTwo, stats().coRatedPairs(2, 100).value());
        assertEquals(11, stats().coRatedPairs(1, 100).value().size()); // 11 distinct pairs share at least one user
        assertEquals(overlapTwo.subList(0, 3), stats().coRatedPairs(1, 3).value());
    }

    @Test
    void snapshotIgnoresRatingsCommittedWhileItRuns() throws SQLException {
        JdbcRatingRepository writer = new JdbcRatingRepository(
                new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password())));

        long[] seen = database.inSnapshot("snapshot test", connection -> {
            long before = revision(connection);
            writer.upsert(1, 4, 5);                  // commits on another connection while the snapshot is open
            long during = revision(connection);
            return new long[]{before, during};
        });

        assertEquals(0, seen[0]);
        assertEquals(0, seen[1]);                    // same snapshot: the new commit is invisible
        assertEquals(1, scalar("SELECT ratings_revision FROM data_state"));
    }

    @Test
    void badArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> stats().popularCandidates(1, 0));
        assertThrows(IllegalArgumentException.class, () -> stats().coRatedWith(1, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> stats().coRatedWith(1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> stats().coRatedPairs(0, 10));
        assertThrows(IllegalArgumentException.class, () -> stats().coRatedPairs(1, 0));
    }

    private static long revision(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT ratings_revision FROM data_state WHERE id = 1");
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
