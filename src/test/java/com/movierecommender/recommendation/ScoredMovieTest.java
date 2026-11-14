package com.movierecommender.recommendation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScoredMovieTest {
    @Test
    void storesAMovieAndItsPredictedRating() {
        ScoredMovie result= new ScoredMovie(10, 3.5);
        assertEquals(10, result.movieId());
        assertEquals(3.5, result.predictedRating());
    }

    @Test
    void rejectsInvalidIdsAndPredictedRatings() {
        assertThrows(IllegalArgumentException.class, () -> new ScoredMovie(0, 3));
        assertThrows(IllegalArgumentException.class, () -> new ScoredMovie(10, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new ScoredMovie(10, 0.9));
        assertThrows(IllegalArgumentException.class, () -> new ScoredMovie(10, 5.1));
    }
}
