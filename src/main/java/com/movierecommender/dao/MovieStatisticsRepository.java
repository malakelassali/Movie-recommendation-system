package com.movierecommender.dao;

import com.movierecommender.domain.Movie;

import java.util.Collection;
import java.util.List;
import java.util.Map;


public interface MovieStatisticsRepository {

    Revisioned<Map<Integer, MovieStats>> statsFor(Collection<Integer> movieIds);


    Revisioned<List<PopularMovie>> popularCandidates(int userId, int limit);

    Revisioned<List<CoRatedPair>> coRatedWith(int movieId, int minOverlap, int limit);

    Revisioned<List<CoRatedPair>> coRatedPairs(int minOverlap, int limit);

    record MovieStats(int movieId, int ratingCount, double averageRating) {
    }

    record PopularMovie(Movie movie, int ratingCount, double averageRating) {
    }

    record CoRatedPair(int movieId, int otherMovieId, int overlap) {
    }
}
