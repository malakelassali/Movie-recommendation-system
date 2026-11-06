package com.movierecommender.evaluation;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MetricsTest {
    @Test
    void rmseMatchesHandCalculatedErrors() {
        assertEquals(Math.sqrt(2.0 / 3), Metrics.rmse(
                List.of(5.0, 3.0, 1.0), List.of(4.0, 3.0, 2.0)), 1e-12);
    }

    @Test
    void exactPredictionsHaveZeroRmse() {
        assertEquals(0, Metrics.rmse(List.of(1.0, 5.0), List.of(1.0, 5.0)));
    }

    @Test
    void rmseRejectsEmptyOrMisalignedInputs() {
        assertThrows(IllegalArgumentException.class, () -> Metrics.rmse(List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(List.of(5.0), List.of(4.0, 3.0)));
    }

    @Test
    void rmseRejectsNonfiniteValues() {
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(List.of(Double.NaN), List.of(3.0)));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(List.of(3.0), List.of(Double.POSITIVE_INFINITY)));
    }

    @Test
    void rmsePreservesRepresentableVerySmallErrors() {
        assertEquals(Double.MIN_VALUE, Metrics.rmse(
                Collections.nCopies(4, Double.MIN_VALUE), Collections.nCopies(4, 0.0)));
    }

    @Test
    void rmseHandlesLargeErrorsWithoutSquaringOverflow() {
        assertEquals(1e200, Metrics.rmse(List.of(1e200, -1e200), List.of(0.0, 0.0)), 1e185);
    }

    @Test
    void metricsAcceptSequentialListsAndRmseDoesNotClipPredictions() {
        assertEquals(Math.sqrt(2.0), Metrics.rmse(
                new LinkedList<>(List.of(1.0, 5.0)), new LinkedList<>(List.of(-1.0, 5.0))), 1e-12);
        assertEquals(0.5, Metrics.precisionAtK(
                new LinkedList<>(List.of(10, 20, 30)), Set.of(10, 30), 2));
    }

    @Test
    void rmseRejectsNullEntriesAndNonrepresentableDifferences() {
        assertThrows(NullPointerException.class, () -> Metrics.rmse(null, List.of(1.0)));
        assertThrows(NullPointerException.class, () -> Metrics.rmse(List.of(1.0), null));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(Arrays.asList((Double) null), List.of(1.0)));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(List.of(1.0), Arrays.asList((Double) null)));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.rmse(List.of(Double.MAX_VALUE), List.of(-Double.MAX_VALUE)));
    }

    @Test
    void precisionMatchesKnownRelevantMovies() {
        assertEquals(2.0 / 3, Metrics.precisionAtK(List.of(10, 20, 30), Set.of(10, 30, 40), 3), 1e-12);
    }

    @Test
    void precisionOnlyCountsTheFirstKRecommendations() {
        assertEquals(0.5, Metrics.precisionAtK(List.of(10, 20, 30), Set.of(10, 30), 2));
    }

    @Test
    void shortRecommendationListsKeepKAsDenominator() {
        assertEquals(0.1, Metrics.precisionAtK(List.of(10), Set.of(10), 10));
        assertEquals(0, Metrics.precisionAtK(List.of(), Set.of(10), 10));
        assertEquals(0, Metrics.precisionAtK(List.of(10), Set.of(), 10));
    }

    @Test
    void precisionRejectsNonpositiveKDuplicateRecommendationsAndInvalidIds() {
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10), Set.of(10), 0));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10, 10), Set.of(10), 2));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(0), Set.of(10), 1));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10), Set.of(-1), 1));
    }

    @Test
    void precisionAtTenMatchesACompleteRanking() {
        assertEquals(0.3, Metrics.precisionAtK(
                List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), Set.of(2, 5, 9, 11), 10));
    }

    @Test
    void precisionValidatesTheWholeRankingIncludingTheTail() {
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10, 20, 10), Set.of(10), 1));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10), Set.of(10), -1));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(Arrays.asList(10, null), Set.of(10), 1));
        assertThrows(IllegalArgumentException.class,
                () -> Metrics.precisionAtK(List.of(10), Collections.singleton(null), 1));
    }
}
