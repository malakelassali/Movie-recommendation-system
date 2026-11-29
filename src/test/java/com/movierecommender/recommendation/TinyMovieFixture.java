package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;

import java.util.List;

public final class TinyMovieFixture {
    public static final List<Integer> MOVIE_IDS= List.of(10, 20, 30, 40, 50, 60);

    // Columns follow MOVIE_IDS; zero means the user has not rated that movie.
    //       10 20 30 40 50 60
    // U1     5  1  3  0  0  0
    // U2     5  1  3  5  3  1
    // U3     4  2  3  4  2  3
    // U4     1  5  3  1  5  3
    // U5     5  0  0  1  5  5
    private static final List<Rating> RATINGS= List.of(
            new Rating(1, 10, 5), new Rating(1, 20, 1), new Rating(1, 30, 3),
            new Rating(2, 10, 5), new Rating(2, 20, 1), new Rating(2, 30, 3),
            new Rating(2, 40, 5), new Rating(2,50, 3), new Rating(2, 60, 1),
            new Rating(3, 10, 4), new Rating(3, 20, 2), new Rating(3, 30, 3),
            new Rating(3, 40, 4), new Rating(3, 50, 2), new Rating(3, 60, 3),
            new Rating(4, 10, 1), new Rating(4, 20, 5), new Rating(4, 30, 3),
            new Rating(4, 40, 1), new Rating(4, 50, 5), new Rating(4, 60,3),
            new Rating(5, 10, 5), new Rating(5, 40, 1),
            new Rating(5, 50, 5), new Rating(5, 60, 5));

    private TinyMovieFixture() {
    }

    public static RatingSnapshot training() {
        return RatingSnapshot.from(1, RATINGS);
    }
}
