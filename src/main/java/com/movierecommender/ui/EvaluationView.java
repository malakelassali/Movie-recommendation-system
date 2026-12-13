package com.movierecommender.ui;

import com.movierecommender.evaluation.EvaluationConfig;
import com.movierecommender.evaluation.EvaluationExporter;
import com.movierecommender.evaluation.EvaluationReport;
import com.movierecommender.evaluation.EvaluationRunner;
import com.movierecommender.evaluation.EvaluationResult;
import com.movierecommender.evaluation.MovieLensEvaluationLoader;
import javafx.concurrent.Task;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Function;

final class EvaluationView extends ScrollPane {
    private final Executor workers;
    private final TextField seed = new TextField("42");
    private final TextField folder = new TextField("data/movielens/ml-100k");
    private final Button run = new Button("Run evaluation");
    private final Button export = new Button("Export CSV and JSON");
    private final Label status = new Label("Choose the MovieLens 100K folder to evaluate.");
    private final VBox results = new VBox(16);
    private EvaluationReport report;

    EvaluationView(Executor workers) {
        this.workers = workers;
        setFitToWidth(true);
        var title = new Label("Evaluate recommendation methods");
        title.getStyleClass().add("section-title");
        var browse = new Button("Browse");
        browse.setOnAction(event -> {
            Path selected = chooseDirectory("Choose the MovieLens 100K folder");
            if (selected != null) folder.setText(selected.toString());
        });
        folder.setPrefColumnCount(32);
        seed.setPrefColumnCount(9);
        status.setWrapText(true);
        export.setDisable(true);
        run.setOnAction(event -> evaluate());
        export.setOnAction(event -> export());
        var body = new VBox(14, title, new Label("MovieLens 100K folder"),
                new HBox(8, folder, browse), new HBox(8, new Label("Split seed"), seed),
                new Label("MovieLens u1 split | 10% of training for validation | top 10 | relevant at 4 stars or higher"),
                new HBox(8, run, export), status, results);
        body.setPadding(new Insets(24, 32, 24, 32));
        setContent(body);
    }

    private void evaluate() {
        final Path input;
        final long splitSeed;
        try {
            input = Path.of(folder.getText().strip());
            splitSeed = Long.parseLong(seed.getText().strip());
        } catch (IllegalArgumentException error) {
            status.setText("Enter a valid dataset folder and a whole-number seed.");
            return;
        }

        var defaults = EvaluationConfig.defaults();
        var config = new EvaluationConfig(defaults.validationFraction(), splitSeed, defaults.candidates());
        var task = new Task<EvaluationReport>() {
            @Override
            protected EvaluationReport call() throws Exception {
                var dataset = MovieLensEvaluationLoader.load(input);
                return new EvaluationRunner().run(dataset, config, "unknown-desktop-build", true);
            }
        };
        task.setOnSucceeded(event -> {
            report = task.getValue();
            showReport();
            finish("Evaluation complete.");
        });
        task.setOnFailed(event -> finish("Evaluation failed. Check that the folder contains u1.base, u1.test and u.item. "
                + task.getException().getMessage()));
        run.setDisable(true);
        export.setDisable(true);
        status.setText("Evaluating all six methods. You can switch screens while this runs.");
        workers.execute(task);
    }

    private void finish(String message) {
        status.setText(message);
        run.setDisable(false);
        export.setDisable(report == null);
    }

    private void showReport() {
        var summary = new Label(String.format(Locale.ROOT,
                "Split seed %d | validation %.0f%% | %d eligible users | relevance threshold %d/5",
                report.split().seed(), 100 * report.split().validationFraction(),
                report.eligibleUserIds().size(), report.split().relevanceThreshold()));
        summary.setWrapText(true);
        var table = new TableView<EvaluationResult>(FXCollections.observableArrayList(report.results()));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(220);
        table.getColumns().add(column("Method", this::method));
        table.getColumns().add(column("RMSE (stars)", row -> format("%.4f", row.rmse())));
        table.getColumns().add(column("Precision@10", row -> row.precisionAt10().isPresent()
                ? format("%.2f%%", 100 * row.precisionAt10().orElseThrow()) : "Undefined"));
        table.getColumns().add(column("Eligible users", row -> Integer.toString(row.eligibleUsers())));
        table.getColumns().add(column("Test ratings", row -> Integer.toString(row.testRatings())));
        table.getColumns().add(column("Fallbacks", row -> format("%.2f%%", row.fallbackRate() * 100)));
        table.getColumns().add(column("Tune / fit / score (s)", row -> String.format(Locale.ROOT,
                "%.2f / %.2f / %.2f", row.tuningNanos() / 1e9, row.trainingNanos() / 1e9,
                row.scoringNanos() / 1e9)));

        results.getChildren().setAll(summary, table,
                chart("RMSE (stars, lower is better)", row -> row.rmse(), false),
                chart("Precision@10 (%, higher is better)",
                        row -> row.precisionAt10().orElse(Double.NaN) * 100, true));
        for (var row : report.results()) {
            int epochs = row.selection().selectedEpochs();
            var details = new Label(method(row) + " | " + row.selection().config()
                    + (epochs >= 0 ? " | selected epochs " + epochs : ""));
            details.setWrapText(true);
            results.getChildren().add(details);
        }
    }

    private TableColumn<EvaluationResult, String> column(String title, Function<EvaluationResult, String> value) {
        var column = new TableColumn<EvaluationResult, String>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setSortable(false);
        return column;
    }

    private String format(String pattern, double value) {
        return String.format(Locale.ROOT, pattern, value);
    }

    private BarChart<String, Number> chart(String title, Function<EvaluationResult, Double> value, boolean percent) {
        var axis = percent ? new NumberAxis(0, 100, 20) : new NumberAxis();
        axis.setLabel(title);
        var chart = new BarChart<String, Number>(new CategoryAxis(), axis);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(280);
        var series = new XYChart.Series<String, Number>();
        for (var row : report.results()) {
            double score = value.apply(row);
            if (Double.isFinite(score)) series.getData().add(new XYChart.Data<>(method(row), score));
        }
        chart.getData().add(series);
        return chart;
    }

    private String method(EvaluationResult row) {
        return row.algorithm().name().replace('_', ' ');
    }

    private void export() {
        Path output = chooseDirectory("Choose where to save evaluation reports");
        if (output == null) return;
        EvaluationReport selected = report;
        var task = new Task<Void>() {
            @Override
            protected Void call() throws Exception {
                EvaluationExporter.writeJson(selected, output.resolve("evaluation.json"));
                EvaluationExporter.writeCsv(selected, output.resolve("evaluation.csv"));
                return null;
            }
        };
        task.setOnSucceeded(event -> finish("Saved evaluation.json and evaluation.csv in " + output));
        task.setOnFailed(event -> finish("Export failed. " + task.getException().getMessage()));
        run.setDisable(true);
        export.setDisable(true);
        workers.execute(task);
    }

    private Path chooseDirectory(String title) {
        var chooser = new DirectoryChooser();
        chooser.setTitle(title);
        var selected = chooser.showDialog(getScene().getWindow());
        return selected == null ? null : selected.toPath();
    }
}
