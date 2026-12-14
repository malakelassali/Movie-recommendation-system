package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Movie;
import com.movierecommender.recommendation.Explanation;
import com.movierecommender.recommendation.PopularityBaseline;
import com.movierecommender.recommendation.ScoredMovie;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Community baseline scores and evidence use the same rating snapshot. */
// Adapter: turn baseline scores into screen results.
public final class BaselineRecommendationStrategy implements RecommendationStrategy {
    private final double smoothing;

    public BaselineRecommendationStrategy(double smoothing) {
        if (!Double.isFinite(smoothing) || smoothing < 0) {
            throw new IllegalArgumentException("Smoothing must be finite and nonnegative");
        }
        this.smoothing = smoothing;
    }

    @Override
    public String name() {
        return "Community baseline";
    }

    @Override
    public List<RecommendationItem> recommend(RatingSnapshot snapshot, List<Movie> catalogue,
                                              int userId, int limit) {
        Map<Integer, Movie> movies = catalogue.stream()
                .collect(Collectors.toMap(Movie::id, Function.identity()));
        var engine = new PopularityBaseline(snapshot, smoothing);
        return engine.recommend(userId, movies.keySet(), limit).stream()
                .map(score -> new RecommendationItem(movies.get(score.movieId()), score,
                        explanation(snapshot, userId, score)))
                .toList();
    }

    private RecommendationExplanation explanation(RatingSnapshot snapshot, int userId, ScoredMovie score) {
        int movieId = score.movieId();
        var evidence = Explanation.baseline(name(), userId, movieId, snapshot, OptionalDouble.of(score.predictedRating()));
        int count = snapshot.movieRatingCount(movieId);
        double global = snapshot.globalMean().orElseThrow();
        if (count == 0) {
            return new RecommendationExplanation(
                    "No ratings for this movie. The estimate uses the overall rating average.",
                    List.of(String.format(Locale.ROOT, "Overall average: %.3f / 5", global),
                            "This movie has no observed ratings in the captured snapshot."),
                    evidence);
        }
        double mean = snapshot.movieMean(movieId).orElseThrow();
        return new RecommendationExplanation(
                smoothing == 0 ? "Average of this movie's community ratings."
                        : "Estimated from community ratings, smoothed toward the overall average.",
                List.of("Observed ratings for this movie: " + count,
                        String.format(Locale.ROOT, "Movie average: %.3f / 5", mean),
                        String.format(Locale.ROOT, "Overall average: %.3f / 5", global),
                        String.format(Locale.ROOT, "Smoothing weight: %.1f", smoothing),
                        "Formula: (count × movie average + weight × overall average) / (count + weight)"),
                evidence);
    }
}
