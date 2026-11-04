package com.movierecommender.data;

import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RatingSnapshotTest {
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
