package com.movierecommender.service;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.recommendation.TrainingListener;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

// Cache: keep the last completed model available during training.
public final class MatrixFactorizationModelStore {
    private final AtomicReference<Stored> current= new AtomicReference<>();
    private final AtomicLong requests= new AtomicLong();

    public Optional<MatrixFactorizationRecommender> current() {
        return Optional.ofNullable(current.get()).map(Stored::model);
    }

    public MatrixFactorizationRecommender getOrTrain(RatingSnapshot snapshot, TrainingConfig config) {
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(config);
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Model training was interrupted");
        }
        Stored stored= current.get();
        if (stored != null && stored.snapshot().revision() == snapshot.revision()
                && stored.snapshot().ratings().equals(snapshot.ratings()) && stored.model().config().equals(config)) {
            return stored.model();
        }
        var model= train(snapshot, config, stats -> {}, () -> false);
        if (model.cancelled()) {
            throw new CancellationException("Model training was interrupted");
        }
        return model;
    }

    public MatrixFactorizationRecommender train(RatingSnapshot snapshot, TrainingConfig config,
                                                TrainingListener listener, BooleanSupplier cancellationRequested) {
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(config);
        Objects.requireNonNull(listener);
        Objects.requireNonNull(cancellationRequested);
        long request= requests.incrementAndGet();
        var model= MatrixFactorizationRecommender.fit(snapshot, java.util.List.of(), config, listener, cancellationRequested);
        if (!model.cancelled()) {
            // A newer training request must not be replaced by an older result.
            current.updateAndGet(previous -> requests.get() == request ? new Stored(snapshot, model) : previous);
        }
        return model;
    }

    private record Stored(RatingSnapshot snapshot, MatrixFactorizationRecommender model) {}
}
