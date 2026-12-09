package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MatrixFactorizationRecommenderTest {
    private static final double TOLERANCE = 1e-12;

    @Test
    void oneSgdStepUsesTheOldFactorsForBothUpdates() {
        var parameters = new MatrixFactorizationRecommender.Parameters(
                new double[]{0.1}, new double[]{-0.2},
                new double[][]{{0.2, -0.1}}, new double[][]{{0.4, 0.3}});
        // Prediction = 3 + .1 - .2 + .08 - .03 = 2.95; error = 4 - 2.95 = 1.05.
        parameters.update(0, 0, 4, 3, 0.01, 0.02);
        assertEquals(0.11048, parameters.userBiases[0], TOLERANCE);
        assertEquals(-0.18946, parameters.movieBiases[0], TOLERANCE);
        assertArrayEquals(new double[]{0.20416, -0.09683}, parameters.userFactors[0], TOLERANCE);
        assertArrayEquals(new double[]{0.40202, 0.29889}, parameters.movieFactors[0], TOLERANCE);
    }

    @Test
    void seededTrainingIsIndependentOfInputOrderAndLearnsTinyData() {
        var training = training();
        var reversed = new ArrayList<>(training.ratings());
        Collections.reverse(reversed);
        var config = config(250);
        var events = new ArrayList<EpochStats>();
        var first = MatrixFactorizationRecommender.fit(training, List.of(), config, events::add, () -> false);
        var second = MatrixFactorizationRecommender.fit(RatingSnapshot.from(7, reversed), config);
        assertEquals(250, events.size());
        assertTrue(events.getLast().trainingMse() < events.getFirst().trainingMse() * 0.1);
        assertTrue(events.getLast().trainingMse() < 0.1);
        assertEquals(250, first.completedEpochs());
        assertEquals(250, first.selectedEpoch());
        assertFalse(first.cancelled());
        assertEquals(7, first.snapshotRevision());
        for (Rating rating : training.ratings()) {
            assertEquals(first.predict(rating.userId(), rating.movieId()),
                    second.predict(rating.userId(), rating.movieId()));
        }
        assertEquals(OptionalDouble.empty(), events.getFirst().validationRmse());
    }

    @Test
    void retainsTheBestValidationEpochInsteadOfTheLastEpoch() {
        var training = RatingSnapshot.from(9, List.of(new Rating(10, 100, 5), new Rating(20, 200, 1)));
        var validation = List.of(new Rating(10, 200, 1), new Rating(20, 100, 5));
        var events = new ArrayList<EpochStats>();
        var model = MatrixFactorizationRecommender.fit(training, validation, config(100), events::add, () -> false);
        var initial = MatrixFactorizationRecommender.fit(training, validation, config(100), stats -> {}, () -> true);
        double best = validationRmse(initial, validation);
        int bestEpoch = 0;
        for (EpochStats event : events) {
            if (event.validationRmse().orElseThrow() < best) {
                best = event.validationRmse().orElseThrow();
                bestEpoch = event.epoch();
            }
        }
        assertEquals(bestEpoch, model.selectedEpoch());
        assertEquals(best, validationRmse(model, validation), TOLERANCE);
        assertTrue(bestEpoch < model.completedEpochs());
    }

    @Test
    void latentFactorsLearnOpposingTastesThatBiasesCannotExplain() {
        var training = RatingSnapshot.from(4, List.of(
                new Rating(10, 100, 5), new Rating(10, 200, 1),
                new Rating(20, 100, 1), new Rating(20, 200, 5)));
        var config = new TrainingConfig(2, 0.03, 0.01, 500, 42, 2);
        var events = new ArrayList<EpochStats>();
        var model = MatrixFactorizationRecommender.fit(training, List.of(), config, events::add, () -> false);
        // All user and movie means are 3, so biases alone cannot fit this pattern.
        assertTrue(events.getLast().trainingMse() < 0.01);
        for (Rating rating : training.ratings()) {
            assertEquals(rating.stars(), model.predict(rating.userId(), rating.movieId()).orElseThrow(), 0.1);
        }
    }

    @Test
    void unreasonableLearningRatesFailClearlyInsteadOfReturningNonfinitePredictions() {
        var config = new TrainingConfig(2, Double.MAX_VALUE, 0, 10, 42, 2);
        var error = assertThrows(IllegalStateException.class,
                () -> MatrixFactorizationRecommender.fit(training(), config));
        assertTrue(error.getMessage().contains("diverged"));
    }

    @Test
    void validationNeverChangesTrainingMeansOrUpdates() {
        var training = training();
        var lowEvents = new ArrayList<EpochStats>();
        var highEvents = new ArrayList<EpochStats>();
        var low = MatrixFactorizationRecommender.fit(training, List.of(new Rating(10, 300, 1)),
                config(10), lowEvents::add, () -> false);
        var high = MatrixFactorizationRecommender.fit(training, List.of(new Rating(10, 300, 5)),
                config(10), highEvents::add, () -> false);
        assertEquals(lowEvents.stream().map(EpochStats::trainingMse).toList(),
                highEvents.stream().map(EpochStats::trainingMse).toList());
        assertEquals(low.globalMean(), high.globalMean());
        assertEquals(3, low.globalMean().orElseThrow());
        assertEquals(MatrixFactorizationPrediction.FallbackReason.UNKNOWN_MOVIE,
                low.predictWithExplanation(10, 300).fallbackReason());
        assertThrows(IllegalArgumentException.class, () -> MatrixFactorizationRecommender.fit(
                training, List.of(new Rating(10, 100, 1)), config(1), stats -> {}, () -> false));
    }

    @Test
    void cancellationDiscardsAPartialEpoch() {
        var training = training();
        var checks = new AtomicInteger();
        var events = new ArrayList<EpochStats>();
        // One check before each epoch and each observed update: stop during epoch two.
        var cancelled = MatrixFactorizationRecommender.fit(training, List.of(), config(10), events::add,
                () -> checks.incrementAndGet() == training.ratings().size() + 4);
        var oneEpoch = MatrixFactorizationRecommender.fit(training, config(1));
        assertTrue(cancelled.cancelled());
        assertEquals(1, cancelled.completedEpochs());
        assertEquals(1, cancelled.selectedEpoch());
        assertEquals(1, events.size());
        for (Rating rating : training.ratings()) {
            assertEquals(oneEpoch.predict(rating.userId(), rating.movieId()),
                    cancelled.predict(rating.userId(), rating.movieId()));
        }
    }

    @Test
    void callbacksCanCancelAndThreadInterruptionIsPreserved() {
        var stop = new AtomicBoolean();
        var model = MatrixFactorizationRecommender.fit(training(), List.of(), config(10),
                stats -> stop.set(true), stop::get);
        assertTrue(model.cancelled());
        assertEquals(1, model.completedEpochs());
        Thread.currentThread().interrupt();
        try {
            var interrupted = MatrixFactorizationRecommender.fit(training(), config(10));
            assertTrue(interrupted.cancelled());
            assertEquals(0, interrupted.completedEpochs());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void predictionsCarryActualComponentsAndColdStartsUseTheBaseline() {
        var training = training();
        var model = MatrixFactorizationRecommender.fit(training, config(20));
        var evidence = model.predictWithExplanation(10, 100);
        assertEquals(MatrixFactorizationPrediction.FallbackReason.NONE, evidence.fallbackReason());
        assertEquals(7, evidence.snapshotRevision());
        assertEquals(10, evidence.userId());
        assertEquals(100, evidence.movieId());
        assertEquals(evidence.globalMean().orElseThrow() + evidence.userBias().orElseThrow()
                        + evidence.movieBias().orElseThrow() + evidence.latentInteraction().orElseThrow(),
                evidence.unclampedRating().orElseThrow(), TOLERANCE);
        assertEquals(Math.clamp(evidence.unclampedRating().orElseThrow(), 1, 5),
                model.predict(10, 100).orElseThrow());
        var baseline = new PopularityBaseline(training, config(20).fallbackSmoothing());
        var unknownUser = model.predictWithExplanation(999, 100);
        assertEquals(MatrixFactorizationPrediction.FallbackReason.UNKNOWN_USER, unknownUser.fallbackReason());
        assertEquals(baseline.predict(100), unknownUser.predictedRating());
        assertTrue(unknownUser.userBias().isEmpty());
        assertTrue(unknownUser.unclampedRating().isEmpty());
        assertEquals(MatrixFactorizationPrediction.FallbackReason.UNKNOWN_MOVIE,
                model.predictWithExplanation(10, 999).fallbackReason());
        assertEquals(baseline.predict(999), model.predict(10, 999));
        var empty = MatrixFactorizationRecommender.fit(RatingSnapshot.from(0, List.of()), config(10));
        assertTrue(empty.predict(10, 100).isEmpty());
        assertEquals(MatrixFactorizationPrediction.FallbackReason.NO_TRAINING_RATINGS,
                empty.predictWithExplanation(10, 100).fallbackReason());
        assertEquals(0, empty.completedEpochs());
    }

    @Test
    void recommendationsExcludeRatedMoviesDeduplicateAndBreakTiesById() {
        var model = MatrixFactorizationRecommender.fit(training(), config(10));
        assertEquals(List.of(new ScoredMovie(300, 3), new ScoredMovie(400, 3)),
                model.recommend(10, List.of(400, 100, 300, 400, 200), 10));
        assertEquals(List.of(new ScoredMovie(300, 3)), model.recommend(10, List.of(400, 300), 1));
        assertTrue(model.recommend(10, List.of(300), 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> model.predict(0, 100));
        assertThrows(IllegalArgumentException.class, () -> model.recommend(10, List.of(0), 0));
        assertThrows(IllegalArgumentException.class, () -> model.recommend(10, List.of(100), -1));
    }

    @Test
    void configurationRejectsInvalidHyperparameters() {
        assertEquals(new TrainingConfig(20, 0.005, 0.02, 50, 42, 10), TrainingConfig.defaults());
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(0, .01, .02, 10, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(2, Double.NaN, .02, 10, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(2, 0, .02, 10, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(2, .01, -1, 10, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(2, .01, .02, 0, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TrainingConfig(2, .01, .02, 10, 1, Double.POSITIVE_INFINITY));
    }

    private static RatingSnapshot training() {
        return RatingSnapshot.from(7, List.of(new Rating(10, 100, 5), new Rating(10, 200, 1),
                new Rating(20, 100, 5), new Rating(20, 200, 1)));
    }

    private static TrainingConfig config(int epochs) {
        return new TrainingConfig(3, 0.02, 0.01, epochs, 42, 2);
    }

    private static double validationRmse(MatrixFactorizationRecommender model, List<Rating> validation) {
        return Math.sqrt(validation.stream().mapToDouble(rating -> {
            double error = rating.stars() - model.predict(rating.userId(), rating.movieId()).orElseThrow();
            return error * error;
        }).average().orElseThrow());
    }
}
