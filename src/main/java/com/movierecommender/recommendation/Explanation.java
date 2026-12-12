package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/** Shared evidence for a score, without screen text. */
public record Explanation(String method, Kind kind, int userId, int movieId, long snapshotRevision,
                           OptionalDouble predictedRating, OptionalDouble referenceMean,
                           OptionalDouble unclampedRating, List<Contribution> contributions,
                           Optional<FactorComponents> factors, FallbackReason fallbackReason) {
    public enum Kind { BASELINE, USER_BASED, ITEM_BASED, MATRIX_FACTORIZATION }
    public enum SourceType { USER, MOVIE }
    public enum FallbackReason {
        NONE, NO_TRAINING_RATINGS, UNKNOWN_USER, UNKNOWN_MOVIE, INSUFFICIENT_HISTORY,
        NO_ELIGIBLE_NEIGHBOURS, NO_RATING_SUPPORT, MODEL_NOT_TRAINED
    }

    public Explanation {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(fallbackReason);
        Objects.requireNonNull(factors);
        contributions= List.copyOf(contributions);
        if (method == null || method.isBlank() || userId <= 0 || movieId <= 0 || snapshotRevision < 0) {
            throw new IllegalArgumentException("Method and prediction IDs must be valid");
        }
        for (OptionalDouble value : new OptionalDouble[]{predictedRating, referenceMean, unclampedRating}) {
            Objects.requireNonNull(value);
            if (value.isPresent() && !Double.isFinite(value.orElseThrow())) {
                throw new IllegalArgumentException("Score values must be finite");
            }
        }
        if (predictedRating.isPresent() && (predictedRating.orElseThrow() < 1 || predictedRating.orElseThrow() > 5)) {
            throw new IllegalArgumentException("Predicted rating must be between 1 and 5");
        }
        if (fallbackReason == FallbackReason.NO_TRAINING_RATINGS) {
            if (predictedRating.isPresent() || referenceMean.isPresent()) {
                throw new IllegalArgumentException("Empty training data cannot supply a score or average");
            }
        } else if (predictedRating.isEmpty()) {
            throw new IllegalArgumentException("Nonempty training data must supply a score");
        }
        if (fallbackReason != FallbackReason.NONE) {
            if (!contributions.isEmpty() || factors.isPresent() || unclampedRating.isPresent()) {
                throw new IllegalArgumentException("Fallbacks cannot contain learned scoring support");
            }
            if (fallbackReason == FallbackReason.MODEL_NOT_TRAINED && kind != Kind.MATRIX_FACTORIZATION) {
                throw new IllegalArgumentException("Missing-model fallback is only for matrix factorization");
            }
        } else {
            if (referenceMean.isEmpty()) {
                throw new IllegalArgumentException("A model score needs its reference average");
            }
            switch (kind) {
                case USER_BASED, ITEM_BASED -> {
                    if (contributions.isEmpty() || factors.isPresent() || unclampedRating.isEmpty()) {
                        throw new IllegalArgumentException("Collaborative scores need neighbour contributions");
                    }
                }
                case MATRIX_FACTORIZATION -> {
                    if (factors.isEmpty() || !contributions.isEmpty() || unclampedRating.isEmpty()) {
                        throw new IllegalArgumentException("Factor scores need their actual components");
                    }
                }
                case BASELINE -> {
                    if (!contributions.isEmpty() || factors.isPresent() || unclampedRating.isPresent()) {
                        throw new IllegalArgumentException("Baseline scores do not use learned contributions");
                    }
                }
            }
        }
        var sourceIds= new HashSet<Integer>();
        for (Contribution contribution : contributions) {
            SourceType expected= kind == Kind.USER_BASED ? SourceType.USER : SourceType.MOVIE;
            if (contribution.sourceType() != expected || !sourceIds.add(contribution.sourceId())
                    || contribution.sourceId() == (expected == SourceType.USER ? userId : movieId)) {
                throw new IllegalArgumentException("Scoring sources must be distinct and exclude the target");
            }
        }
    }

    public boolean isStale(long currentRevision) {
        if (currentRevision < 0) {
            throw new IllegalArgumentException("Current revision must be nonnegative");
        }
        return snapshotRevision != currentRevision;
    }

    public List<Contribution> supportingContributions() {
        return contributions.stream().filter(value -> value.weightedDeviation() > 0).toList();
    }

    // Static factories: keep the engine's actual scoring values.
    public static Explanation from(String method, UserBasedPrediction prediction) {
        return new Explanation(method, Kind.USER_BASED, prediction.userId(), prediction.movieId(),
                prediction.snapshotRevision(), prediction.predictedRating(), prediction.userMean(), prediction.unclampedRating(),
                prediction.contributions().stream().map(value -> new Contribution(SourceType.USER, value.userId(),
                        value.overlap(), value.similarity(), value.rating(), value.userMean())).toList(),
                Optional.empty(), FallbackReason.valueOf(prediction.fallbackReason().name()));
    }

    public static Explanation from(String method, ItemBasedPrediction prediction) {
        return new Explanation(method, Kind.ITEM_BASED, prediction.userId(), prediction.movieId(),
                prediction.snapshotRevision(), prediction.predictedRating(), prediction.movieMean(), prediction.unclampedRating(),
                prediction.contributions().stream().map(value -> new Contribution(SourceType.MOVIE, value.movieId(),
                        value.overlap(), value.similarity(), value.rating(), value.movieMean())).toList(),
                Optional.empty(), FallbackReason.valueOf(prediction.fallbackReason().name()));
    }

    public static Explanation from(String method, MatrixFactorizationPrediction prediction) {
        Optional<FactorComponents> factors= prediction.fallbackReason() == MatrixFactorizationPrediction.FallbackReason.NONE
                ? Optional.of(new FactorComponents(prediction.globalMean().orElseThrow(), prediction.userBias().orElseThrow(),
                        prediction.movieBias().orElseThrow(), prediction.latentInteraction().orElseThrow())) : Optional.empty();
        return new Explanation(method, Kind.MATRIX_FACTORIZATION, prediction.userId(), prediction.movieId(),
                prediction.snapshotRevision(), prediction.predictedRating(), prediction.globalMean(),
                prediction.unclampedRating(), List.of(), factors, FallbackReason.valueOf(prediction.fallbackReason().name()));
    }

    public static Explanation baseline(String method, int userId, int movieId,
                                        RatingSnapshot snapshot, OptionalDouble score) {
        FallbackReason reason= snapshot.globalMean().isEmpty() ? FallbackReason.NO_TRAINING_RATINGS
                : snapshot.movieMean(movieId).isEmpty() ? FallbackReason.UNKNOWN_MOVIE : FallbackReason.NONE;
        return baselineScore(method, Kind.BASELINE, userId, movieId, snapshot, score, reason);
    }

    public static Explanation untrained(String method, int userId, int movieId,
                                         RatingSnapshot snapshot, OptionalDouble score) {
        FallbackReason reason= snapshot.globalMean().isEmpty() ? FallbackReason.NO_TRAINING_RATINGS : FallbackReason.MODEL_NOT_TRAINED;
        return baselineScore(method, Kind.MATRIX_FACTORIZATION, userId, movieId, snapshot, score, reason);
    }

    private static Explanation baselineScore(String method, Kind kind, int userId, int movieId,
                                               RatingSnapshot snapshot, OptionalDouble score, FallbackReason reason) {
        OptionalDouble mean= snapshot.movieMean(movieId).isPresent() ? snapshot.movieMean(movieId) : snapshot.globalMean();
        return new Explanation(method, kind, userId, movieId, snapshot.revision(), score, mean,
                OptionalDouble.empty(), List.of(), Optional.empty(), reason);
    }

    public record Contribution(SourceType sourceType, int sourceId, int overlap,
                                double similarity, double rating, double mean) {
        public Contribution {
            Objects.requireNonNull(sourceType);
            if (sourceId <= 0 || overlap <= 0 || !Double.isFinite(similarity) || similarity <= 0 || similarity > 1
                    || !Double.isFinite(rating) || rating < 1 || rating > 5 || !Double.isFinite(mean) || mean < 1 || mean > 5) {
                throw new IllegalArgumentException("Invalid scoring contribution");
            }
        }

        public double weightedDeviation() {
            return similarity * (rating - mean);
        }
    }

    public record FactorComponents(double globalMean, double userBias, double movieBias, double latentInteraction) {
        public FactorComponents {
            if (!Double.isFinite(globalMean) || globalMean < 1 || globalMean > 5 || !Double.isFinite(userBias)
                    || !Double.isFinite(movieBias) || !Double.isFinite(latentInteraction)) {
                throw new IllegalArgumentException("Invalid factor score components");
            }
        }

        public double rawScore() {
            return globalMean + userBias + movieBias + latentInteraction;
        }
    }
}
