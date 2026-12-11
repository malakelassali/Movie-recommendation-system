package com.movierecommender.evaluation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalDouble;

public final class EvaluationExporter {
    private static final Gson SETTINGS= new Gson();
    // Builder: configure JSON once.
    // Adapters: handle optional scores and method names.
    private static final Gson RECORD_JSON= new GsonBuilder().serializeNulls()
            .registerTypeAdapter(OptionalDouble.class, (JsonSerializer<OptionalDouble>) (value, type, context) ->
                    value.isPresent() ? new JsonPrimitive(value.orElseThrow()) : JsonNull.INSTANCE)
            .registerTypeHierarchyAdapter(AlgorithmConfig.class, (JsonSerializer<AlgorithmConfig>) (value, type, context) -> {
                var object= SETTINGS.toJsonTree(value, value.getClass()).getAsJsonObject();
                object.addProperty("algorithm", value.algorithm().name());
                return object;
            }).create();
    // Add the calculated fallback rate.
    private static final Gson JSON= RECORD_JSON.newBuilder()
            .registerTypeAdapter(EvaluationResult.class, (JsonSerializer<EvaluationResult>) (value, type, context) -> {
                var object= RECORD_JSON.toJsonTree(value).getAsJsonObject();
                object.addProperty("fallbackRate", value.fallbackRate());
                return object;
            }).create();

    private EvaluationExporter() {}

    public static void writeJson(EvaluationReport report, Path target) throws IOException {
        write(target, JSON.newBuilder().setPrettyPrinting().create().toJson(report) + "\n");
    }

    public static void writeCsv(EvaluationReport report, Path target) throws IOException {
        var output= new StringBuilder();
        output.append("schema_version,protocol,commit_id,working_tree_dirty,algorithm,selected_config,selected_epochs,")
                .append("validation_rmse,test_ratings,rmse,precision_at_10,eligible_users,fallback_count,fallback_rate,")
                .append("tuning_nanos,training_nanos,scoring_nanos,split_seed,validation_fraction,")
                .append("training_sha256,test_sha256,catalogue_sha256,checksum_format,outer_training_sha256,")
                .append("inner_training_sha256,validation_sha256,outer_training_ratings,inner_training_ratings,")
                .append("validation_ratings,precision_k,relevance_threshold,eligible_user_ids,")
                .append("training_source,test_source,catalogue_source,validation_trials\n");
        for (EvaluationResult result : report.results()) {
            var dataset= report.dataset();
            var split= report.split();
            List<Object> cells= List.of(report.schemaVersion(), split.protocol(), report.commitId(), report.workingTreeDirty(),
                    result.algorithm(), JSON.toJson(result.selection().config()), result.selection().selectedEpochs(),
                    result.selection().rmse(), result.testRatings(), result.rmse(),
                    result.precisionAt10().isPresent() ? result.precisionAt10().orElseThrow() : "",
                    result.eligibleUsers(), result.fallbackCount(), result.fallbackRate(), result.tuningNanos(),
                    result.trainingNanos(), result.scoringNanos(), split.seed(), split.validationFraction(),
                    dataset.trainingSha256(), dataset.testSha256(), dataset.catalogueSha256(), dataset.checksumFormat(),
                    split.outerTrainingSha256(), split.innerTrainingSha256(), split.validationSha256(),
                    split.outerTrainingRatings(), split.innerTrainingRatings(), split.validationRatings(),
                    split.precisionK(), split.relevanceThreshold(), JSON.toJson(report.eligibleUserIds()),
                    dataset.trainingSource(), dataset.testSource(), dataset.catalogueSource(), JSON.toJson(result.trials()));
            output.append(cells.stream().map(value -> "\"" + value.toString().replace("\"", "\"\"") + "\"")
                    .collect(java.util.stream.Collectors.joining(","))).append('\n');
        }
        write(target, output.toString());
    }

    private static void write(Path target, String contents) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Files.writeString(target, contents, StandardCharsets.UTF_8);
    }
}
