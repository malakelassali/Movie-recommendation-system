package com.movierecommender.recommendation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

/** Immutable biased matrix factorization model fitted only from observed training ratings. */
public final class MatrixFactorizationRecommender {
    private final RatingSnapshot training;
    private final TrainingConfig config;
    private final Map<Integer, Integer> users;
    private final Map<Integer, Integer> movies;
    private final Parameters parameters;
    private final PopularityBaseline baseline;
    private final int completedEpochs;
    private final int selectedEpoch;
    private final boolean cancelled;

    private MatrixFactorizationRecommender(RatingSnapshot training, TrainingConfig config,
                                          Map<Integer, Integer> users, Map<Integer, Integer> movies,
                                          Parameters parameters, int completedEpochs,
                                          int selectedEpoch, boolean cancelled) {
        this.training= training;
        this.config= config;
        this.users= users;
        this.movies= movies;
        this.parameters= parameters;
        baseline= new PopularityBaseline(training, config.fallbackSmoothing());
        this.completedEpochs= completedEpochs;
        this.selectedEpoch= selectedEpoch;
        this.cancelled= cancelled;
    }

    public static MatrixFactorizationRecommender fit(RatingSnapshot training, TrainingConfig config) {
        return fit(training, List.of(), config, stats -> {}, () -> false);
    }

    /** Recreate the starting model when validation chooses no training. */
    public static MatrixFactorizationRecommender initialize(RatingSnapshot training, TrainingConfig config) {
        Objects.requireNonNull(training, "Training snapshot must not be null");
        Objects.requireNonNull(config, "Training configuration must not be null");
        Map<Integer, Integer> users= indices(training.userIds());
        Map<Integer, Integer> movies= indices(training.movieIds());
        Parameters initial= Parameters.initialize(users.size(), movies.size(), config.factors(), new Random(config.seed()));
        return new MatrixFactorizationRecommender(training, config, users, movies, initial, 0, 0, false);
    }

    /**
     * The callback runs synchronously after each completed epoch. Cancellation returns
     * the best completed model, discarding partial updates, and preserves interrupt status.
     * Validation pairs must be disjoint from training; they never enter SGD or means.
     */
    public static MatrixFactorizationRecommender fit(RatingSnapshot training, Collection<Rating> validation,
                                                    TrainingConfig config, TrainingListener listener,
                                                    BooleanSupplier cancellationRequested) {
        Objects.requireNonNull(training, "Training snapshot must not be null");
        Objects.requireNonNull(config, "Training configuration must not be null");
        Objects.requireNonNull(listener, "Training listener must not be null");
        Objects.requireNonNull(cancellationRequested, "Cancellation supplier must not be null");
        List<Rating> heldOut= RatingSnapshot.from(0, validation).ratings();
        for (Rating rating : heldOut) {
            if (training.ratingsByUser(rating.userId()).containsKey(rating.movieId())) {
                throw new IllegalArgumentException("Validation pairs must not appear in training");
            }
        }
        if (training.ratings().isEmpty() && !heldOut.isEmpty()) {
            throw new IllegalArgumentException("Validation requires nonempty training data");
        }
        Map<Integer, Integer> users= indices(training.userIds());
        Map<Integer, Integer> movies= indices(training.movieIds());
        Random random= new Random(config.seed());
        Parameters working= Parameters.initialize(users.size(), movies.size(), config.factors(), random);
        MatrixFactorizationRecommender initial= new MatrixFactorizationRecommender(
                training, config, users, movies, working.copy(), 0, 0, false);
        if (training.ratings().isEmpty()) {
            return initial;
        }
        double mean= training.globalMean().orElseThrow();
        Parameters selected= initial.parameters;
        double bestValidation= heldOut.isEmpty() ? Double.POSITIVE_INFINITY
                : initial.validationRmse(heldOut);
        int completedEpochs= 0;
        int selectedEpoch= 0;
        boolean cancelled= false;
        List<Rating> order= new ArrayList<>(training.ratings());
        trainingLoop:
        for (int epoch= 1; epoch <= config.maxEpochs(); epoch++) {
            if (shouldCancel(cancellationRequested)) {
                cancelled= true;
                break;
            }
            Collections.shuffle(order, random);
            for (Rating rating : order) {
                if (shouldCancel(cancellationRequested)) {
                    cancelled= true;
                    break trainingLoop;
                }
                working.update(users.get(rating.userId()), movies.get(rating.movieId()), rating.stars(),
                        mean, config.learningRate(), config.regularization());
            }
            var current= new MatrixFactorizationRecommender(
                    training, config, users, movies, working, epoch, epoch, false);
            double mse= current.trainingMse();
            OptionalDouble validationRmse= heldOut.isEmpty() ? OptionalDouble.empty()
                    : OptionalDouble.of(current.validationRmse(heldOut));
            if (heldOut.isEmpty() || validationRmse.orElseThrow() < bestValidation) {
                selected= working.copy();
                selectedEpoch= epoch;
                bestValidation= validationRmse.orElse(Double.POSITIVE_INFINITY);
            }
            completedEpochs= epoch;
            listener.onEpoch(new EpochStats(epoch, mse, validationRmse));
        }
        return new MatrixFactorizationRecommender(training, config, users, movies,
                selected, completedEpochs, selectedEpoch, cancelled);
    }

    public long snapshotRevision() {
        return training.revision();
    }

    public TrainingConfig config() {
        return config;
    }

    public OptionalDouble globalMean() {
        return training.globalMean();
    }

    public int completedEpochs() {
        return completedEpochs;
    }

    /** Zero identifies the seeded initial model when validation never improved or no epoch finished. */
    public int selectedEpoch() {
        return selectedEpoch;
    }

    public boolean cancelled() {
        return cancelled;
    }

    public OptionalDouble predict(int userId, int movieId) {
        return predictWithExplanation(userId, movieId).predictedRating();
    }

    public MatrixFactorizationPrediction predictWithExplanation(int userId, int movieId) {
        if (userId <= 0 || movieId <= 0) {
            throw new IllegalArgumentException("User and movie IDs must be positive");
        }
        if (training.globalMean().isEmpty()) {
            return fallback(userId, movieId, MatrixFactorizationPrediction.FallbackReason.NO_TRAINING_RATINGS);
        }
        Integer user= users.get(userId);
        Integer movie= movies.get(movieId);
        if (user == null) {
            return fallback(userId, movieId, MatrixFactorizationPrediction.FallbackReason.UNKNOWN_USER);
        }
        if (movie == null) {
            return fallback(userId, movieId, MatrixFactorizationPrediction.FallbackReason.UNKNOWN_MOVIE);
        }
        double interaction= parameters.interaction(user, movie);
        double raw= finite(training.globalMean().orElseThrow() + parameters.userBiases[user]
                + parameters.movieBiases[movie] + interaction);
        return new MatrixFactorizationPrediction(userId, movieId, snapshotRevision(), globalMean(),
                OptionalDouble.of(parameters.userBiases[user]), OptionalDouble.of(parameters.movieBiases[movie]),
                OptionalDouble.of(interaction), OptionalDouble.of(raw), OptionalDouble.of(Math.clamp(raw, 1, 5)),
                MatrixFactorizationPrediction.FallbackReason.NONE);
    }

    public List<ScoredMovie> recommend(int userId, Collection<Integer> candidateMovieIds, int limit) {
        return recommendWithExplanations(userId, candidateMovieIds, limit).stream()
                .map(result -> new ScoredMovie(result.movieId(), result.predictedRating().orElseThrow()))
                .toList();
    }

    public List<MatrixFactorizationPrediction> recommendWithExplanations(
            int userId, Collection<Integer> candidateMovieIds, int limit) {
        Objects.requireNonNull(candidateMovieIds, "Candidates must not be null");
        if (userId <= 0 || limit < 0) {
            throw new IllegalArgumentException("User ID must be positive and limit nonnegative");
        }
        var candidates= new TreeSet<Integer>();
        for (Integer movieId : candidateMovieIds) {
            if (movieId == null || movieId <= 0) {
                throw new IllegalArgumentException("Candidate movie IDs must be positive");
            }
            candidates.add(movieId);
        }
        if (limit == 0 || training.globalMean().isEmpty()) {
            return List.of();
        }
        candidates.removeAll(training.ratingsByUser(userId).keySet());
        return candidates.stream().map(movieId -> predictWithExplanation(userId, movieId))
                .sorted(Comparator.comparingDouble((MatrixFactorizationPrediction result) ->
                                result.predictedRating().orElseThrow()).reversed()
                        .thenComparingInt(MatrixFactorizationPrediction::movieId))
                .limit(limit).toList();
    }

    private MatrixFactorizationPrediction fallback(int userId, int movieId,
                                                   MatrixFactorizationPrediction.FallbackReason reason) {
        return new MatrixFactorizationPrediction(userId, movieId, snapshotRevision(), globalMean(),
                OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
                baseline.predict(movieId), reason);
    }

    private double trainingMse() {
        double sum= 0;
        double mean= training.globalMean().orElseThrow();
        for (Rating rating : training.ratings()) {
            double error= rating.stars() - parameters.raw(users.get(rating.userId()), movies.get(rating.movieId()), mean);
            sum += error * error;
        }
        return finite(sum / training.ratings().size());
    }

    private double validationRmse(List<Rating> validation) {
        double sum= 0;
        for (Rating rating : validation) {
            double error= rating.stars() - predict(rating.userId(), rating.movieId()).orElseThrow();
            sum += error * error;
        }
        return finite(Math.sqrt(sum / validation.size()));
    }

    private static Map<Integer, Integer> indices(Collection<Integer> ids) {
        Map<Integer, Integer> result= new HashMap<>();
        for (int id : new TreeSet<>(ids)) {
            result.put(id, result.size());
        }
        return Map.copyOf(result);
    }

    private static boolean shouldCancel(BooleanSupplier requested) {
        return Thread.currentThread().isInterrupted() || requested.getAsBoolean();
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalStateException("Training diverged; reduce the learning rate or regularization");
        }
        return value;
    }

    // Kept private to the package so a hand-calculated update can be tested directly.
    static final class Parameters {
        final double[] userBiases;
        final double[] movieBiases;
        final double[][] userFactors;
        final double[][] movieFactors;

        Parameters(double[] userBiases, double[] movieBiases, double[][] userFactors, double[][] movieFactors) {
            this.userBiases= userBiases;
            this.movieBiases= movieBiases;
            this.userFactors= userFactors;
            this.movieFactors= movieFactors;
        }

        static Parameters initialize(int users, int movies, int factors, Random random) {
            double[][] userFactors= new double[users][factors];
            double[][] movieFactors= new double[movies][factors];
            for (double[][] matrix : new double[][][]{userFactors, movieFactors}) {
                for (double[] vector : matrix) {
                    for (int factor= 0; factor < factors; factor++) {
                        vector[factor]= random.nextGaussian() * 0.1;
                    }
                }
            }
            return new Parameters(new double[users], new double[movies], userFactors, movieFactors);
        }

        double interaction(int user, int movie) {
            double dot= 0;
            for (int factor= 0; factor < userFactors[user].length; factor++) {
                dot += userFactors[user][factor] * movieFactors[movie][factor];
            }
            return finite(dot);
        }

        double raw(int user, int movie, double mean) {
            return finite(mean + userBiases[user] + movieBiases[movie] + interaction(user, movie));
        }

        void update(int user, int movie, double stars, double mean, double rate, double regularization) {
            double error= stars - raw(user, movie, mean);
            userBiases[user]= finite(userBiases[user] + rate * (error - regularization * userBiases[user]));
            movieBiases[movie]= finite(movieBiases[movie] + rate * (error - regularization * movieBiases[movie]));
            for (int factor= 0; factor < userFactors[user].length; factor++) {
                double oldUser= userFactors[user][factor];
                double oldMovie= movieFactors[movie][factor];
                userFactors[user][factor]= finite(oldUser + rate * (error * oldMovie - regularization * oldUser));
                movieFactors[movie][factor]= finite(oldMovie + rate * (error * oldUser - regularization * oldMovie));
            }
        }

        Parameters copy() {
            return new Parameters(userBiases.clone(), movieBiases.clone(),
                    java.util.Arrays.stream(userFactors).map(double[]::clone).toArray(double[][]::new),
                    java.util.Arrays.stream(movieFactors).map(double[]::clone).toArray(double[][]::new));
        }
    }
}
