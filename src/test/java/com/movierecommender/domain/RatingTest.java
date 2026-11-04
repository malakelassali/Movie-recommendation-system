package com.movierecommender.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RatingTest {
    @Test
    void acceptsTheWholeStarBoundaries() {
        assertEquals(1, new Rating(1, 1, 1).stars());
        assertEquals(5, new Rating(1, 1, 5).stars());
    }

    @Test
    void rejectsInvalidIdsAndStars() {
        assertThrows(IllegalArgumentException.class, () -> new Rating(0, 1, 3));
        assertThrows(IllegalArgumentException.class, () -> new Rating(1, -1, 3));
        assertThrows(IllegalArgumentException.class, () -> new Rating(1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Rating(1, 1, 6));
    }
}
