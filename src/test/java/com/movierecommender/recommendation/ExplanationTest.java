package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ExplanationTest {
    @Test
    void userEvidenceKeepsSignedValuesAndSeparatesPositiveSupport() {
        var snapshot = TinyMovieFixture.training();
        var engine = new UserBasedRecommender(snapshot, new PearsonSimilarity(), 2, 2, 2);
        var prediction = engine.predictWithExplanation(1, 50);
        var explanation = Explanation.from("User-based Pearson", prediction);
        assertEquals(Explanation.Kind.USER_BASED, explanation.kind());
        assertEquals(prediction.predictedRating(), explanation.predictedRating());
        assertEquals(2, explanation.contributions().size());
        assertTrue(explanation.supportingContributions().isEmpty());
        assertEquals(0, explanation.contributions().get(0).weightedDeviation());
        assertEquals(-1, explanation.contributions().get(1).weightedDeviation(), 1e-12);
        assertEquals(prediction.unclampedRating().orElseThrow(), reconstruct(explanation), 1e-12);
        assertEquals(List.of(2, 3), Explanation.from("User-based Pearson", engine.predictWithExplanation(1, 40))
                .supportingContributions().stream().map(Explanation.Contribution::sourceId).toList());
        assertFalse(explanation.isStale(snapshot.revision()));
        assertTrue(explanation.isStale(snapshot.revision() + 1));
        assertThrows(UnsupportedOperationException.class, explanation.contributions()::clear);
    }

    @Test
    void itemEvidenceComesFromTheMoviesUsedInScoring() {
        var snapshot = ItemMovieFixture.training();
        var config = new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2);
        var engine = new ItemBasedRecommender(snapshot, config, 2, 2);
        var prediction = engine.predictWithExplanation(1, 30);
        var explanation = Explanation.from("Item-based Pearson", prediction);
        assertEquals(Explanation.Kind.ITEM_BASED, explanation.kind());
        assertEquals(List.of(10, 20), explanation.contributions().stream()
                .map(Explanation.Contribution::sourceId).toList());
        assertTrue(explanation.contributions().stream()
                .allMatch(value -> value.sourceType() == Explanation.SourceType.MOVIE));
        assertEquals(prediction.unclampedRating().orElseThrow(), reconstruct(explanation), 1e-12);
        assertEquals(List.of(10), explanation.supportingContributions().stream()
                .map(Explanation.Contribution::sourceId).toList());
    }

    @Test
    void factorEvidenceContainsActualComponentsWithoutInventedNeighbours() {
        var model = MatrixFactorizationRecommender.fit(TinyMovieFixture.training(),
                new TrainingConfig(2, .02, .01, 5, 42, 2));
        var prediction = model.predictWithExplanation(1, 40);
        var explanation = Explanation.from("Matrix factorization", prediction);
        var factors = explanation.factors().orElseThrow();
        assertEquals(prediction.unclampedRating().orElseThrow(), factors.rawScore(), 1e-12);
        assertTrue(explanation.contributions().isEmpty());
        assertTrue(explanation.supportingContributions().isEmpty());
        assertEquals(Explanation.Kind.MATRIX_FACTORIZATION, explanation.kind());
    }

    @Test
    void fallbacksCarryTheReasonAndNoInventedScoringSupport() {
        var snapshot = TinyMovieFixture.training();
        var user = new UserBasedRecommender(snapshot, new PearsonSimilarity(), 2, 2, 2);
        var unknown = Explanation.from("User", user.predictWithExplanation(999, 40));
        assertEquals(Explanation.FallbackReason.UNKNOWN_USER, unknown.fallbackReason());
        assertTrue(unknown.contributions().isEmpty());
        assertTrue(unknown.unclampedRating().isEmpty());
        var item = new ItemBasedRecommender(snapshot,
                new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2), 2, 2);
        assertEquals(Explanation.FallbackReason.UNKNOWN_MOVIE,
                Explanation.from("Item", item.predictWithExplanation(1, 999)).fallbackReason());
        var empty = new UserBasedRecommender(RatingSnapshot.from(0, List.of()), new PearsonSimilarity(), 2, 2, 2);
        assertTrue(Explanation.from("User", empty.predictWithExplanation(1, 40)).predictedRating().isEmpty());
    }

    @Test
    void aFallbackCannotClaimNeighbourContributions() {
        var source = Explanation.from("User", new UserBasedRecommender(TinyMovieFixture.training(),
                new PearsonSimilarity(), 2, 2, 2).predictWithExplanation(1, 40));
        assertThrows(IllegalArgumentException.class, () -> new Explanation(source.method(), source.kind(),
                source.userId(), source.movieId(), source.snapshotRevision(), source.predictedRating(),
                source.referenceMean(), java.util.OptionalDouble.empty(), source.contributions(), Optional.empty(),
                Explanation.FallbackReason.UNKNOWN_USER));
    }

    private static double reconstruct(Explanation explanation) {
        double numerator = explanation.contributions().stream().mapToDouble(Explanation.Contribution::weightedDeviation).sum();
        double denominator = explanation.contributions().stream().mapToDouble(Explanation.Contribution::similarity).sum();
        return explanation.referenceMean().orElseThrow() + numerator / denominator;
    }
}
