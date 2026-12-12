package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;

import java.util.List;

final class ItemMovieFixture {
    private ItemMovieFixture() {
    }

    static RatingSnapshot training() {
        return RatingSnapshot.from(7, List.of(
                new Rating(1, 10, 5), new Rating(1, 20, 1),
                new Rating(2, 10, 1), new Rating(2, 20, 2), new Rating(2, 30, 1),
                new Rating(2, 40, 5), new Rating(2, 50, 2),
                new Rating(3, 10, 2), new Rating(3, 20, 3), new Rating(3, 30, 2),
                new Rating(3, 40, 3), new Rating(3, 50, 3),
                new Rating(4, 10, 3), new Rating(4, 20, 4), new Rating(4, 30, 3),
                new Rating(4, 40, 1), new Rating(4, 50, 4)));
    }
}
