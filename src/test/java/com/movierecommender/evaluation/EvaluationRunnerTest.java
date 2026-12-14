package com.movierecommender.evaluation;

import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.TrainingConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.movierecommender.evaluation.EvaluationFixture.config;
import static com.movierecommender.evaluation.EvaluationFixture.dataset;
import static org.junit.jupiter.api.Assertions.*;

class EvaluationRunnerTest {
    @Test
    void comparesEveryMethodOnTheSameRatingsAndEligibleUsers() {
        var report = new EvaluationRunner().run(dataset(), config(), "fixture-commit", false);
        assertEquals(6, report.results().size());
        assertEquals(List.of(1, 2, 99), report.eligibleUserIds());
        assertEquals(Set.of(AlgorithmConfig.Method.values()), report.results().stream()
                .map(EvaluationResult::algorithm).collect(Collectors.toSet()));
        for (var result : report.results()) {
            assertEquals(5, result.testRatings());
            assertEquals(3, result.eligibleUsers());
            assertTrue(Double.isFinite(result.rmse()));
            assertTrue(result.precisionAt10().isPresent());
            assertTrue(result.fallbackCount() >= 0 && result.fallbackCount() <= 5);
            assertTrue(result.tuningNanos() >= 0 && result.trainingNanos() >= 0 && result.scoringNanos() >= 0);
        }
        var baseline = report.results().getFirst();
        // Training means: global = 3, movie 1 = 3.75, movie 3 = 3.
        assertEquals(Math.sqrt(7.5625 / 5), baseline.rmse(), 1e-12);
        assertEquals(0.1, baseline.precisionAt10().orElseThrow(), 1e-12);
        assertEquals(0, baseline.fallbackCount());
        assertEquals("fixture-commit", report.commitId());
        assertFalse(report.workingTreeDirty());
        assertEquals(11, report.split().outerTrainingRatings());
        assertEquals(2, report.split().validationRatings());
        assertEquals(9, report.split().innerTrainingRatings());
    }

    @Test
    void testRatingChangesCannotAffectSplitsSelectionOrFittedPredictions() {
        var original = dataset();
        var changed = EvaluationDataset.of(original.trainingRatings(), original.testRatings().stream()
                .map(rating -> new Rating(rating.userId(), rating.movieId(), 6 - rating.stars())).toList(),
                original.catalogueIds());
        var runner = new EvaluationRunner();
        var first = runner.prepare(original, config());
        var second = runner.prepare(changed, config());
        assertEquals(first.split(), second.split());
        assertNotEquals(original.manifest().testSha256(), changed.manifest().testSha256());
        for (int i = 0; i < first.models().size(); i++) {
            var left = first.models().get(i);
            var right = second.models().get(i);
            assertEquals(left.selection(), right.selection());
            assertEquals(left.trials(), right.trials());
            for (int userId : List.of(1, 2, 99)) {
                assertEquals(left.model().rank(userId, original.catalogueIds(), 16),
                        right.model().rank(userId, original.catalogueIds(), 16));
            }
        }
    }

    @Test
    void seededRunsAndValidationSplitsIgnoreInputOrder() {
        var dataset = dataset();
        var reversed = new ArrayList<>(dataset.trainingRatings());
        Collections.reverse(reversed);
        var other = EvaluationDataset.of(reversed, dataset.testRatings(), dataset.catalogueIds());
        var first = new EvaluationRunner().prepare(dataset, config());
        var second = new EvaluationRunner().prepare(other, config());
        assertEquals(first.split(), second.split());
        for (int i = 0; i < first.models().size(); i++) {
            assertEquals(first.models().get(i).selection(), second.models().get(i).selection());
            assertEquals(first.models().get(i).trials(), second.models().get(i).trials());
        }
    }

    @Test
    void selectsLowestValidationErrorWithStableTiesAndRefitsTheWholeTrainingSet() {
        var candidates = new ArrayList<>(config().candidates());
        candidates.add(new AlgorithmConfig.Baseline(10));
        candidates.add(new AlgorithmConfig.MatrixFactorization(new TrainingConfig(3, .02, .01, 12, 7, 0)));
        var config = new EvaluationConfig(.25, 7, candidates);
        var prepared = new EvaluationRunner().prepare(dataset(), config);
        for (var fitted : prepared.models()) {
            var best = fitted.trials().getFirst();
            for (var trial : fitted.trials()) {
                if (trial.rmse() < best.rmse()) {
                    best = trial;
                }
            }
            assertEquals(best, fitted.selection());
            // User 1 rated movie 2 in outer training, even if it was held out for validation.
            assertFalse(fitted.model().rank(1, List.of(1, 2), 2).stream()
                    .anyMatch(prediction -> prediction.movieId() == 2));
            assertEquals(EvaluationDataset.snapshot(dataset().trainingRatings()).revision(), fitted.snapshotRevision());
        }
    }

    @Test
    void baselineTrialReportsPrecisionOnValidationRatings() {
        var source = EvaluationDataset.of(List.of(new Rating(1, 1, 5), new Rating(2, 1, 5)),
                List.of(new Rating(3, 12, 5)), dataset().catalogueIds());
        var config = new EvaluationConfig(.5, 7, config().candidates());
        var baseline = new EvaluationRunner().run(source, config, "fixture", false).results().getFirst();
        // Movie 1 wins the tie by ID. The validation user likes it, and the test user likes movie 12.
        assertEquals(.1, baseline.selection().precisionAt10().orElseThrow(), 1e-12);
        assertEquals(0, baseline.precisionAt10().orElseThrow());
    }

    @Test
    void excludesUsersWithoutRelevantItemsOrTenCandidatesAndReportsUndefinedPrecision() {
        var source = dataset();
        var smallCatalogue = Set.of(1, 2, 3, 4, 5);
        var small = EvaluationDataset.of(source.trainingRatings(), source.testRatings(), smallCatalogue);
        var report = new EvaluationRunner().run(small, config(), "fixture", true);
        assertTrue(report.workingTreeDirty());
        assertTrue(report.results().getFirst().selection().precisionAt10().isEmpty());
        for (var result : report.results()) {
            assertEquals(0, result.eligibleUsers());
            assertTrue(result.precisionAt10().isEmpty());
            assertEquals(5, result.testRatings());
        }
    }

    @Test
    void unsupportedPredictionsAreScoredAndCountedAsFallbacks() {
        var report = new EvaluationRunner().run(dataset(), config(), "fixture", false);
        for (var result : report.results()) {
            if (result.algorithm() != AlgorithmConfig.Method.BASELINE) {
                assertTrue(result.fallbackCount() >= 3);
                assertEquals(result.fallbackCount() / 5.0, result.fallbackRate());
            }
        }
    }

    @Test
    void epochZeroSelectionIsRefittedWithoutAccidentallyTrainingAnEpoch() {
        var training = IntStream.rangeClosed(1, 8).mapToObj(movie ->
                new Rating(movie % 2 + 1, movie, movie % 5 + 1)).toList();
        var dataset = EvaluationDataset.of(training, List.of(new Rating(1, 9, 4)), dataset().catalogueIds());
        var prepared = new EvaluationRunner().prepare(dataset, config());
        var mf = prepared.models().getLast();
        assertEquals(0, mf.selection().selectedEpochs());
        var chosen = (AlgorithmConfig.MatrixFactorization) mf.selection().config();
        var initial = com.movierecommender.recommendation.MatrixFactorizationRecommender.initialize(
                EvaluationDataset.snapshot(training), chosen.training());
        assertFalse(initial.cancelled());
        assertEquals(0, initial.completedEpochs());
        assertEquals(initial.recommendWithExplanations(1, dataset.catalogueIds(), 16).stream()
                        .map(score -> new EvaluationRunner.Prediction(score.movieId(), score.predictedRating().orElseThrow(),
                                score.fallbackReason() != com.movierecommender.recommendation.MatrixFactorizationPrediction.FallbackReason.NONE))
                        .toList(),
                mf.model().rank(1, dataset.catalogueIds(), 16));
    }

    @Test
    void interruptionCannotProduceAnApparentlyCompleteReport() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(java.util.concurrent.CancellationException.class,
                    () -> new EvaluationRunner().run(dataset(), config(), "fixture", false));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void equalValidationErrorsKeepTheFirstConfiguredCandidate() {
        var source = dataset();
        var flat = EvaluationDataset.of(source.trainingRatings().stream()
                        .map(rating -> new Rating(rating.userId(), rating.movieId(), 3)).toList(),
                source.testRatings(), source.catalogueIds());
        var candidates = new ArrayList<>(config().candidates());
        candidates.add(new AlgorithmConfig.Baseline(10));
        var prepared = new EvaluationRunner().prepare(flat, new EvaluationConfig(.25, 7, candidates));
        var baseline = prepared.models().getFirst();
        assertEquals(0, baseline.trials().get(0).rmse());
        assertEquals(0, baseline.trials().get(1).rmse());
        assertEquals(new AlgorithmConfig.Baseline(0), baseline.selection().config());
    }

}
