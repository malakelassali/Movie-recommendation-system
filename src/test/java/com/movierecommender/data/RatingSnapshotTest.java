package com.movierecommender.data;

import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RatingSnapshotTest {
    @Test
    void globalMeanWeightsRatingsRatherThanUserOrMovieMeans() {
        RatingSnapshot snapshot= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 5),
                new Rating(1, 30, 5), new Rating(2, 10, 1)));
        // Four observations total 16. Averaging user means would incorrectly give 3.
        assertEquals(4, snapshot.globalMean().orElseThrow());
        assertEquals(5, snapshot.userMean(1).orElseThrow());
        assertEquals(3, snapshot.movieMean(10).orElseThrow());
        assertTrue(snapshot.userMean(99).isEmpty());
        assertTrue(snapshot.movieMean(99).isEmpty());
        assertEquals(0, snapshot.userRatingCount(99));
        assertEquals(0, snapshot.movieRatingCount(99));
    }

    @Test
    void statisticsDescribeOnlyObservedRatings() {
        RatingSnapshot snapshot= RatingSnapshot.from(1, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1), new Rating(2, 10, 3)));
        assertEquals(3, snapshot.globalMean().orElseThrow());
        assertEquals(3, snapshot.userMean(1).orElseThrow());
        assertEquals(4, snapshot.movieMean(10).orElseThrow());
        assertEquals(2, snapshot.userRatingCount(1));
        assertEquals(2, snapshot.movieRatingCount(10));
        assertEquals(java.util.Set.of(1, 2), snapshot.userIds());
        assertEquals(java.util.Set.of(10, 20), snapshot.movieIds());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.movieIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.userIds().clear());
    }

    @Test
    void unknownIdsAndAnEmptySnapshotHaveNoMeanAndZeroCounts() {
        RatingSnapshot snapshot= RatingSnapshot.from(0, List.of());
        assertTrue(snapshot.globalMean().isEmpty());
        assertTrue(snapshot.userMean(99).isEmpty());
        assertTrue(snapshot.movieMean(99).isEmpty());
        assertEquals(0, snapshot.userRatingCount(99));
        assertEquals(0, snapshot.movieRatingCount(99));
        assertTrue(snapshot.userIds().isEmpty());
        assertTrue(snapshot.movieIds().isEmpty());
    }

    @Test
    void indexesObservedRatingsInBothDirectionsWithoutInventingMissingRatings() {
        RatingSnapshot snapshot = RatingSnapshot.from(7, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 2), new Rating(2, 10, 4)));
        assertEquals(7, snapshot.revision());
        assertEquals(Map.of(10, 5.0, 20, 2.0), snapshot.ratingsByUser(1));
        assertEquals(Map.of(1, 5.0, 2, 4.0), snapshot.ratingsByMovie(10));
        assertFalse(snapshot.ratingsByUser(2).containsKey(20));
        assertTrue(snapshot.ratingsByUser(999).isEmpty());
        assertTrue(snapshot.ratingsByMovie(999).isEmpty());
    }

    @Test
    void isolatesItsDataFromTheCallerAndRejectsMutation() {
        List<Rating> source = new ArrayList<>(List.of(new Rating(1, 10, 5)));
        RatingSnapshot snapshot = RatingSnapshot.from(0, source);
        source.clear();
        assertEquals(1, snapshot.ratings().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.ratings().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.ratingsByUser(1).put(20, 3.0));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.ratingsByMovie(10).clear());
    }

    @Test
    void rejectsDuplicateUserMoviePairsAndInvalidRevisions() {
        assertThrows(IllegalArgumentException.class, () -> RatingSnapshot.from(0, List.of(
                new Rating(1, 10, 5), new Rating(1, 10, 2))));
        assertThrows(IllegalArgumentException.class, () -> RatingSnapshot.from(-1, List.of()));
    }

    @Test
    void acceptsAnEmptyDatasetAndSortsObservedRatingsDeterministically() {
        assertTrue(RatingSnapshot.from(0, List.of()).ratings().isEmpty());
        Rating first = new Rating(1, 10, 5);
        Rating last = new Rating(2, 10, 3);
        assertEquals(List.of(first, last), RatingSnapshot.from(0, List.of(last, first)).ratings());
    }
}
