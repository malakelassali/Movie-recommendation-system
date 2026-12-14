package com.movierecommender.evaluation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.ItemBasedPrediction;
import com.movierecommender.recommendation.ItemBasedRecommender;
import com.movierecommender.recommendation.ItemSimilarityBuilder;
import com.movierecommender.recommendation.ItemSimilarityCache;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.MatrixFactorizationPrediction;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.PopularityBaseline;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.recommendation.UserBasedPrediction;
import com.movierecommender.recommendation.UserBasedRecommender;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;

/** Choose settings on validation, then train and test. */
public final class EvaluationRunner {
    private static final int K= 10;
    private static final int RELEVANCE_THRESHOLD= 4;

    public EvaluationReport run(EvaluationDataset dataset, EvaluationConfig config,
                                String commitId, boolean workingTreeDirty) {
        if (commitId == null || commitId.isBlank()) {
            throw new IllegalArgumentException("Commit ID must not be blank");
        }
        Prepared prepared= prepare(dataset, config);
        var outerTraining= EvaluationDataset.snapshot(dataset.trainingRatings());
        var relevant= eligibleRelevantMovies(dataset.testRatings(), outerTraining, dataset.catalogueIds().size());
        List<Integer> eligible= List.copyOf(relevant.keySet());
        var results= new ArrayList<EvaluationResult>();
        for (Fitted fitted : prepared.models()) {
            checkInterrupted();
            long start= System.nanoTime();
            Errors errors= errors(fitted.model(), dataset.testRatings());
            OptionalDouble precision= precisionAt10(fitted.model(), dataset.catalogueIds(), relevant);
            results.add(new EvaluationResult(fitted.selection().config().algorithm(), fitted.selection(), fitted.trials(),
                    dataset.testRatings().size(), errors.rmse(), precision, eligible.size(), errors.fallbackCount(),
                    fitted.tuningNanos(), fitted.trainingNanos(), System.nanoTime() - start));
        }
        return new EvaluationReport(1, dataset.manifest(), config, prepared.split(), commitId,
                workingTreeDirty, eligible, results);
    }

    // Keep test ratings out of training and model selection.
    Prepared prepare(EvaluationDataset dataset, EvaluationConfig config) {
        Objects.requireNonNull(dataset);
        Objects.requireNonNull(config);
        ValidationSplit split= ValidationSplit.create(dataset.trainingRatings(), config.validationFraction(), config.splitSeed());
        RatingSnapshot outerTraining= EvaluationDataset.snapshot(dataset.trainingRatings());
        var manifest= new EvaluationReport.SplitManifest("movielens-u1-global-validation-v1", config.splitSeed(),
                config.validationFraction(), EvaluationDataset.checksum(dataset.trainingRatings()),
                EvaluationDataset.checksum(split.training().ratings()), EvaluationDataset.checksum(split.validation()),
                outerTraining.revision(), split.training().revision(), dataset.trainingRatings().size(),
                split.training().ratings().size(), split.validation().size(), K, RELEVANCE_THRESHOLD);
        var fitted= new ArrayList<Fitted>();
        var validationRelevant= eligibleRelevantMovies(split.validation(), split.training(), dataset.catalogueIds().size());
        for (var method : AlgorithmConfig.Method.values()) {
            checkInterrupted();
            long start= System.nanoTime();
            var trials= new ArrayList<EvaluationResult.ValidationTrial>();
            var validationPools= new HashMap<ItemSimilarityConfig, ItemSimilarityCache>();
            EvaluationResult.ValidationTrial best= null;
            for (AlgorithmConfig candidate : config.candidates()) {
                if (candidate.algorithm() != method) {
                    continue;
                }
                checkInterrupted();
                Fit fit= fit(candidate, split.training(), split.validation(), -1, validationPools);
                var rankingPrecision= candidate instanceof AlgorithmConfig.Baseline
                        ? precisionAt10(fit.model(), dataset.catalogueIds(), validationRelevant) : OptionalDouble.empty();
                var trial= new EvaluationResult.ValidationTrial(candidate,
                        errors(fit.model(), split.validation()).rmse(), fit.selectedEpochs(), rankingPrecision);
                trials.add(trial);
                if (best == null || trial.rmse() < best.rmse()) {
                    best= trial;
                }
            }
            long tuningNanos= System.nanoTime() - start;
            Objects.requireNonNull(best, "Every method needs a candidate");
            start= System.nanoTime();
            Fit refit= fit(best.config(), outerTraining, List.of(), best.selectedEpochs(), new HashMap<>());
            fitted.add(new Fitted(best, trials, refit.model(), outerTraining.revision(),
                    tuningNanos, System.nanoTime() - start));
        }
        return new Prepared(manifest, fitted);
    }

    // Factory: create the chosen engine.
    private Fit fit(AlgorithmConfig config, RatingSnapshot training, List<Rating> validation, int selectedEpochs,
                    Map<ItemSimilarityConfig, ItemSimilarityCache> itemPools) {
        return switch (config) {
            case AlgorithmConfig.Baseline baseline -> {
                var engine= new PopularityBaseline(training, baseline.smoothing());
                yield new Fit((user, candidates, limit) -> engine.recommend(user, candidates, limit).stream()
                        .map(score -> new Prediction(score.movieId(), score.predictedRating(), false)).toList(), -1);
            }
            case AlgorithmConfig.UserBased userBased -> {
                var engine= new UserBasedRecommender(training, userBased.metric(), userBased.maxNeighbours(),
                        userBased.minOverlap(), userBased.smoothing());
                yield new Fit((user, candidates, limit) -> engine.recommendWithExplanations(user, candidates, limit).stream()
                        .map(score -> new Prediction(score.movieId(), score.predictedRating().orElseThrow(),
                                score.fallbackReason() != UserBasedPrediction.FallbackReason.NONE)).toList(), -1);
            }
            case AlgorithmConfig.ItemBased itemBased -> {
                var neighbours= itemPools.computeIfAbsent(itemBased.similarities(),
                        settings -> new ItemSimilarityBuilder(training, settings).build());
                var engine= new ItemBasedRecommender(training, neighbours, itemBased.maxNeighbours(), itemBased.smoothing());
                yield new Fit((user, candidates, limit) -> engine.recommendWithExplanations(user, candidates, limit).stream()
                        .map(score -> new Prediction(score.movieId(), score.predictedRating().orElseThrow(),
                                score.fallbackReason() != ItemBasedPrediction.FallbackReason.NONE)).toList(), -1);
            }
            case AlgorithmConfig.MatrixFactorization mf -> {
                TrainingConfig parameters= mf.training();
                MatrixFactorizationRecommender engine;
                if (selectedEpochs == 0) {
                    engine= MatrixFactorizationRecommender.initialize(training, parameters);
                } else if (selectedEpochs > 0) {
                    var refitConfig= new TrainingConfig(parameters.factors(), parameters.learningRate(),
                            parameters.regularization(), selectedEpochs, parameters.seed(), parameters.fallbackSmoothing());
                    engine= MatrixFactorizationRecommender.fit(training, refitConfig);
                } else {
                    engine= MatrixFactorizationRecommender.fit(training, validation, parameters, stats -> {}, () -> false);
                }
                if (engine.cancelled()) {
                    throw new CancellationException("Matrix factorization evaluation was interrupted");
                }
                yield new Fit((user, candidates, limit) -> engine.recommendWithExplanations(user, candidates, limit).stream()
                        .map(score -> new Prediction(score.movieId(), score.predictedRating().orElseThrow(),
                                score.fallbackReason() != MatrixFactorizationPrediction.FallbackReason.NONE)).toList(),
                        engine.selectedEpoch());
            }
        };
    }

    private Errors errors(Model model, List<Rating> ratings) {
        var byUser= new TreeMap<Integer, List<Rating>>();
        ratings.forEach(rating -> byUser.computeIfAbsent(rating.userId(), key -> new ArrayList<>()).add(rating));
        var actual= new ArrayList<Double>();
        var predicted= new ArrayList<Double>();
        int fallbackCount= 0;
        for (var entry : byUser.entrySet()) {
            checkInterrupted();
            List<Integer> candidates= entry.getValue().stream().map(Rating::movieId).toList();
            Map<Integer, Prediction> scores= new HashMap<>();
            model.rank(entry.getKey(), candidates, candidates.size()).forEach(score -> scores.put(score.movieId(), score));
            for (Rating rating : entry.getValue()) {
                Prediction score= Objects.requireNonNull(scores.get(rating.movieId()), "Every held-out rating needs a score");
                actual.add((double) rating.stars());
                predicted.add(score.rating());
                if (score.fallback()) {
                    fallbackCount++;
                }
            }
        }
        return new Errors(Metrics.rmse(actual, predicted), fallbackCount);
    }

    private OptionalDouble precisionAt10(Model model, Set<Integer> catalogue, Map<Integer, Set<Integer>> relevant) {
        double sum= 0;
        for (var entry : relevant.entrySet()) {
            checkInterrupted();
            var ranked= model.rank(entry.getKey(), catalogue, K).stream().map(Prediction::movieId).toList();
            if (ranked.size() != K) {
                throw new IllegalStateException("Every eligible user must receive ten recommendations");
            }
            sum+= Metrics.precisionAtK(ranked, entry.getValue(), K);
        }
        return relevant.isEmpty() ? OptionalDouble.empty() : OptionalDouble.of(sum / relevant.size());
    }

    private Map<Integer, Set<Integer>> eligibleRelevantMovies(List<Rating> heldOut, RatingSnapshot training, int catalogueSize) {
        Map<Integer, Set<Integer>> relevant= new TreeMap<>();
        for (Rating rating : heldOut) {
            if (rating.stars() >= RELEVANCE_THRESHOLD) {
                relevant.computeIfAbsent(rating.userId(), key -> new java.util.TreeSet<>()).add(rating.movieId());
            }
        }
        relevant.keySet().removeIf(userId -> catalogueSize - training.userRatingCount(userId) < K);
        return relevant;
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Evaluation was interrupted");
        }
    }

    // Adapter: give all engines the same ranking method.
    interface Model {
        List<Prediction> rank(int userId, Collection<Integer> candidates, int limit);
    }

    record Prediction(int movieId, double rating, boolean fallback) {}
    private record Fit(Model model, int selectedEpochs) {}
    private record Errors(double rmse, int fallbackCount) {}

    record Prepared(EvaluationReport.SplitManifest split, List<Fitted> models) {
        Prepared {
            models= List.copyOf(models);
        }
    }

    record Fitted(EvaluationResult.ValidationTrial selection, List<EvaluationResult.ValidationTrial> trials,
                  Model model, long snapshotRevision, long tuningNanos, long trainingNanos) {
        Fitted {
            trials= List.copyOf(trials);
        }
    }
}
