package com.movierecommender.evaluation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AccuracyCheck {
    private AccuracyCheck() {}

    public record Limits(double rmseIncrease, double precisionDrop) {
        public Limits {
            if (!Double.isFinite(rmseIncrease) || rmseIncrease < 0
                    || !Double.isFinite(precisionDrop) || precisionDrop < 0 || precisionDrop > 1) {
                throw new IllegalArgumentException("Accuracy limits must be finite and nonnegative; precision drop must be at most 1");
            }
        }

        public static Limits defaults() {
            return new Limits(.000001, .000001);
        }
    }

    public record Result(List<String> failures) {
        public Result {
            failures= List.copyOf(failures);
        }

        public boolean passed() {
            return failures.isEmpty();
        }
    }

    public static Result compare(Path reference, Path current, Limits limits) throws IOException {
        Snapshot expected= read(reference);
        Snapshot actual= read(current);
        return compare(expected, actual, limits);
    }

    private static Snapshot read(Path path) throws IOException {
        try (var reader= Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return Snapshot.read(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException | JsonParseException exception) {
            throw new IllegalArgumentException("Invalid accuracy report " + path + ": " + exception.getMessage(), exception);
        }
    }

    private static Result compare(Snapshot expected, Snapshot actual, Limits limits) {
        var failures= new ArrayList<String>();
        for (String key : List.of("trainingSha256", "testSha256", "catalogueSha256", "checksumFormat")) {
            same(failures, "Dataset " + key, expected.dataset().get(key), actual.dataset().get(key));
        }
        same(failures, "Evaluation settings", expected.config(), actual.config());
        same(failures, "Split and scoring rules", expected.split(), actual.split());
        same(failures, "Eligible users", expected.users(), actual.users());
        for (var method : AlgorithmConfig.Method.values()) {
            Score before= expected.scores().get(method);
            Score after= actual.scores().get(method);
            same(failures, method + " selected settings", before.config(), after.config());
            same(failures, method + " selected epochs", before.epochs(), after.epochs());
            same(failures, method + " test rating count", before.testRatings(), after.testRatings());
        }
        // Different data or settings need a separate reference.
        if (!failures.isEmpty()) {
            return new Result(failures);
        }
        for (var method : AlgorithmConfig.Method.values()) {
            Score before= expected.scores().get(method);
            Score after= actual.scores().get(method);
            if (after.rmse() > before.rmse() + limits.rmseIncrease()) {
                failures.add(String.format(Locale.ROOT, "%s RMSE increased: reference %.9f, current %.9f, allowed increase %.9f",
                        method, before.rmse(), after.rmse(), limits.rmseIncrease()));
            }
            if (after.precision() < before.precision() - limits.precisionDrop()) {
                failures.add(String.format(Locale.ROOT, "%s precision@10 dropped: reference %.9f, current %.9f, allowed drop %.9f",
                        method, before.precision(), after.precision(), limits.precisionDrop()));
            }
        }
        return new Result(failures);
    }

    private static void same(List<String> failures, String name, Object expected, Object actual) {
        if (!expected.equals(actual)) {
            failures.add(name + " differs from the reference; accuracy cannot be compared");
        }
    }

    private record Score(JsonObject config, int epochs, int testRatings, double rmse, double precision) {}

    private record Snapshot(JsonObject dataset, JsonObject config, JsonObject split,
                            List<Integer> users, Map<AlgorithmConfig.Method, Score> scores) {
        private static Snapshot read(JsonObject root) {
            if (integer(root, "schemaVersion") != 1) {
                throw new IllegalArgumentException("Unsupported report version");
            }
            JsonObject dataset= object(root, "dataset");
            for (String key : List.of("trainingSha256", "testSha256", "catalogueSha256")) {
                if (!text(dataset, key).matches("[0-9a-f]{64}")) {
                    throw new IllegalArgumentException("Invalid dataset hash: " + key);
                }
            }
            text(dataset, "checksumFormat");
            JsonObject config= object(root, "config");
            for (String key : List.of("validationFraction", "splitSeed", "candidates")) {
                required(config, key);
            }
            JsonObject split= object(root, "split");
            for (String key : List.of("protocol", "seed", "validationFraction", "outerTrainingSha256",
                    "innerTrainingSha256", "validationSha256", "outerTrainingRevision", "innerTrainingRevision",
                    "outerTrainingRatings", "innerTrainingRatings", "validationRatings", "precisionK", "relevanceThreshold")) {
                required(split, key);
            }
            var users= new ArrayList<Integer>();
            for (JsonElement value : array(root, "eligibleUserIds")) {
                int id= exactInteger(value);
                if (id <= 0) {
                    throw new IllegalArgumentException("Eligible user IDs must be positive");
                }
                users.add(id);
            }
            if (users.isEmpty() || new HashSet<>(users).size() != users.size()) {
                throw new IllegalArgumentException("Accuracy checks need a nonempty list of distinct eligible users");
            }
            var scores= new EnumMap<AlgorithmConfig.Method, Score>(AlgorithmConfig.Method.class);
            Integer ratingCount= null;
            for (JsonElement value : array(root, "results")) {
                JsonObject result= value.getAsJsonObject();
                var method= AlgorithmConfig.Method.valueOf(text(result, "algorithm"));
                JsonObject selection= object(result, "selection");
                JsonObject selectedConfig= object(selection, "config");
                if (!text(selectedConfig, "algorithm").equals(method.name())) {
                    throw new IllegalArgumentException("Selected settings belong to another method");
                }
                int epochs= integer(selection, "selectedEpochs");
                int testRatings= integer(result, "testRatings");
                if (testRatings <= 0 || integer(result, "eligibleUsers") != users.size()
                        || (ratingCount != null && ratingCount != testRatings)
                        || (method == AlgorithmConfig.Method.MATRIX_FACTORIZATION ? epochs < 0 : epochs != -1)) {
                    throw new IllegalArgumentException("Invalid rating count, eligible user count, or selected epochs");
                }
                ratingCount= testRatings;
                double rmse= number(result, "rmse");
                double precision= number(result, "precisionAt10");
                if (rmse < 0 || precision < 0 || precision > 1) {
                    throw new IllegalArgumentException("Invalid accuracy scores");
                }
                if (scores.put(method, new Score(selectedConfig, epochs, testRatings, rmse, precision)) != null) {
                    throw new IllegalArgumentException("Duplicate method: " + method);
                }
            }
            if (!scores.keySet().equals(EnumSet.allOf(AlgorithmConfig.Method.class))) {
                throw new IllegalArgumentException("Accuracy checks need all six methods");
            }
            return new Snapshot(dataset, config, split, List.copyOf(users), scores);
        }
    }

    private static JsonElement required(JsonObject object, String key) {
        JsonElement value= object.get(key);
        if (value == null || value.isJsonNull()) {
            throw new IllegalArgumentException("Missing value: " + key);
        }
        return value;
    }

    private static JsonObject object(JsonObject parent, String key) {
        return required(parent, key).getAsJsonObject();
    }

    private static JsonArray array(JsonObject parent, String key) {
        return required(parent, key).getAsJsonArray();
    }

    private static String text(JsonObject parent, String key) {
        var value= required(parent, key).getAsJsonPrimitive();
        if (!value.isString() || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected text: " + key);
        }
        return value.getAsString();
    }

    private static int integer(JsonObject parent, String key) {
        return exactInteger(required(parent, key));
    }

    private static int exactInteger(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected an integer");
        }
        return value.getAsBigDecimal().intValueExact();
    }

    private static double number(JsonObject parent, String key) {
        var value= required(parent, key).getAsJsonPrimitive();
        if (!value.isNumber() || !Double.isFinite(value.getAsDouble())) {
            throw new IllegalArgumentException("Expected a finite number: " + key);
        }
        return value.getAsDouble();
    }
}
