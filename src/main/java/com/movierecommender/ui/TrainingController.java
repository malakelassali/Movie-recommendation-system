package com.movierecommender.ui;

import com.movierecommender.data.RatingSnapshotLoader;
import com.movierecommender.recommendation.EpochStats;
import com.movierecommender.recommendation.MatrixFactorizationRecommender;
import com.movierecommender.recommendation.TrainingConfig;
import com.movierecommender.service.RecommendationMethods;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;

import java.util.List;
import java.util.function.Consumer;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TrainingController {
    private final RatingSnapshotLoader snapshots;
    private final Executor workers;
    private final TrainingConfig config = RecommendationMethods.trainingConfig();
    private final XYChart.Series<Number, Number> errors = new XYChart.Series<>();

    private AtomicBoolean cancellation;
    private long queuedRevision = -1;
    private final Consumer<MatrixFactorizationRecommender> publishModel;

    @FXML private Button trainButton;
    @FXML private Button cancelButton;
    @FXML private Label settings;
    @FXML private Label status;
    @FXML private Label modelStatus;
    @FXML private ProgressBar progress;
    @FXML private LineChart<Number, Number> chart;

    public TrainingController(RatingSnapshotLoader snapshots, Executor workers,
                              Consumer<MatrixFactorizationRecommender> publishModel) {
        this.publishModel = publishModel;
        this.snapshots = snapshots;
        this.workers = workers;
    }

    @FXML
    private void initialize() {
        chart.getData().add(errors);
        settings.setText(String.format(Locale.ROOT,
                "%d factors | %d epochs | learning rate %.3f | regularization %.2f | seed %d",
                config.factors(), config.maxEpochs(), config.learningRate(),
                config.regularization(), config.seed()));
    }

    void trainAfterRating(long revision) {
        queuedRevision = Math.max(queuedRevision, revision);
        train();
    }

    @FXML
    private void train() {
        if (cancellation != null) {
            return;
        }

        queuedRevision = -1;
        var stop = new AtomicBoolean();
        cancellation = stop;
        errors.getData().clear();
        progress.setProgress(0);
        trainButton.setDisable(true);
        cancelButton.setDisable(false);
        status.setText("Loading ratings...");

        CompletableFuture.supplyAsync(() -> {
            var snapshot = snapshots.load();
            if (stop.get()) {
                return null;
            }
            if (snapshot.ratings().isEmpty()) {
                throw new IllegalStateException("Add at least one rating before training.");
            }
            return MatrixFactorizationRecommender.fit(snapshot, List.of(), config,
                    epoch -> Platform.runLater(() -> showEpoch(stop, epoch)), stop::get);
        }, workers).whenComplete((trained, failure) ->
                Platform.runLater(() -> finish(stop, trained, failure)));
    }

    @FXML
    private void cancel() {
        if (cancellation != null) {
            queuedRevision = -1;
            cancellation.set(true);
            cancelButton.setDisable(true);
            status.setText("Cancelling training...");
        }
    }

    private void showEpoch(AtomicBoolean stop, EpochStats epoch) {
        if (cancellation != stop || stop.get()) {
            return;
        }
        errors.getData().add(new XYChart.Data<>(epoch.epoch(), epoch.trainingMse()));
        progress.setProgress(epoch.epoch() / (double) config.maxEpochs());
        status.setText(String.format(Locale.ROOT, "Epoch %d of %d | training MSE %.4f",
                epoch.epoch(), config.maxEpochs(), epoch.trainingMse()));
    }

    private void finish(AtomicBoolean stop, MatrixFactorizationRecommender trained, Throwable failure) {
        cancellation = null;
        trainButton.setDisable(false);
        cancelButton.setDisable(true);
        if (stop.get() || (trained != null && trained.cancelled())) {
            status.setText("Training cancelled.");
            if (queuedRevision >= 0) {
                train();
            }
            return;
        }
        if (failure != null) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            status.setText("Training could not finish. " + cause.getMessage());
            if (queuedRevision >= 0) {
                train();
            }
            return;
        }
        publishModel.accept(trained);
        status.setText("Training complete.");
        modelStatus.setText("Session model: ratings revision " + trained.snapshotRevision()
                + ", epoch " + trained.selectedEpoch());
        if (queuedRevision > trained.snapshotRevision()) {
            train();
        } else {
            queuedRevision = -1;
        }
    }
}
