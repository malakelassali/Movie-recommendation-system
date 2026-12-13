package com.movierecommender.evaluation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class AccuracyCheckTest {
    @TempDir
    Path directory;
    private Path reference;
    private Path current;
    private JsonObject report;

    @BeforeEach
    void prepareReports() throws Exception {
        reference = directory.resolve("reference.json");
        current = directory.resolve("current.json");
        var evaluation = new EvaluationRunner().run(EvaluationFixture.dataset(), EvaluationFixture.config(), "reference", false);
        EvaluationExporter.writeJson(evaluation, reference);
        report = JsonParser.parseString(Files.readString(reference)).getAsJsonObject();
        Files.writeString(current, report.toString());
    }

    @Test
    void matchingRunsIgnorePathsTimingsAndGitDetails() throws Exception {
        report.addProperty("commitId", "another-commit");
        report.addProperty("workingTreeDirty", true);
        report.getAsJsonObject("dataset").addProperty("trainingSource", "/jenkins/data/u1.base");
        first().addProperty("trainingNanos", 999999999L);
        save();
        assertTrue(check().passed());
    }

    @Test
    void acceptsImprovementsAndChangesWithinLimits() throws Exception {
        first().addProperty("rmse", first().get("rmse").getAsDouble() + .000001);
        first().addProperty("precisionAt10", first().get("precisionAt10").getAsDouble() - .000001);
        var other = report.getAsJsonArray("results").get(1).getAsJsonObject();
        other.addProperty("rmse", 0);
        other.addProperty("precisionAt10", 1);
        save();
        assertTrue(check().passed());
    }

    @Test
    void reportsBothWorseScoresWithTheMethodAndValues() throws Exception {
        first().addProperty("rmse", first().get("rmse").getAsDouble() + .01);
        first().addProperty("precisionAt10", 0);
        save();
        var result = check();
        assertFalse(result.passed());
        assertEquals(2, result.failures().size());
        assertTrue(result.failures().get(0).contains("BASELINE RMSE increased: reference"));
        assertTrue(result.failures().get(1).contains("BASELINE precision@10 dropped: reference"));
    }

    @Test
    void refusesDifferentDataSettingsSplitsUsersAndSelections() throws Exception {
        List<Consumer<JsonObject>> changes = List.of(
                value -> value.getAsJsonObject("dataset").addProperty("testSha256", "a".repeat(64)),
                value -> value.getAsJsonObject("dataset").addProperty("checksumFormat", "different-format"),
                value -> value.getAsJsonObject("config").addProperty("splitSeed", 999),
                value -> value.getAsJsonObject("split").addProperty("precisionK", 5),
                value -> value.getAsJsonArray("eligibleUserIds").set(0, new com.google.gson.JsonPrimitive(200)),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject()
                        .getAsJsonObject("selection").getAsJsonObject("config").addProperty("smoothing", 99),
                value -> value.getAsJsonArray("results").get(5).getAsJsonObject()
                        .getAsJsonObject("selection").addProperty("selectedEpochs", 1));
        for (var change : changes) {
            report = JsonParser.parseString(Files.readString(reference)).getAsJsonObject();
            change.accept(report);
            save();
            var result = check();
            assertFalse(result.passed());
            assertTrue(result.failures().stream().allMatch(message -> message.contains("cannot be compared")));
        }
    }

    @Test
    void refusesDifferentTestRatingCounts() throws Exception {
        for (var value : report.getAsJsonArray("results")) {
            value.getAsJsonObject().addProperty("testRatings", 6);
        }
        save();
        assertFalse(check().passed());
    }

    @Test
    void rejectsIncompleteDuplicateAndInvalidReports() throws Exception {
        List<Consumer<JsonObject>> changes = List.of(
                value -> value.getAsJsonArray("results").remove(0),
                value -> value.getAsJsonArray("results").add(value.getAsJsonArray("results").get(0).deepCopy()),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().remove("precisionAt10"),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().addProperty("rmse", "NaN"),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().addProperty("rmse", Double.POSITIVE_INFINITY),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().addProperty("precisionAt10", 2),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().addProperty("eligibleUsers", 0),
                value -> value.getAsJsonArray("results").get(0).getAsJsonObject().addProperty("testRatings", 5.5),
                value -> value.getAsJsonObject("dataset").remove("trainingSha256"),
                value -> value.addProperty("schemaVersion", 2));
        for (var change : changes) {
            report = JsonParser.parseString(Files.readString(reference)).getAsJsonObject();
            change.accept(report);
            save();
            assertThrows(IllegalArgumentException.class, this::check);
        }
    }

    @Test
    void missingOrBrokenReferenceCannotPass() throws Exception {
        Files.writeString(reference, "{ broken");
        assertThrows(IllegalArgumentException.class, this::check);
        Files.delete(reference);
        assertThrows(java.io.IOException.class, this::check);
    }

    @Test
    void commandFailsOnRegressionAndAllowsExplicitLimits() throws Exception {
        AccuracyCheckCli.main(new String[]{reference.toString(), current.toString()});
        first().addProperty("rmse", first().get("rmse").getAsDouble() + .01);
        save();
        assertThrows(IllegalStateException.class,
                () -> AccuracyCheckCli.main(new String[]{reference.toString(), current.toString()}));
        AccuracyCheckCli.main(new String[]{reference.toString(), current.toString(), ".02", "0"});
        assertThrows(IllegalArgumentException.class,
                () -> AccuracyCheckCli.main(new String[]{reference.toString(), current.toString(), "-1", "0"}));
    }

    @Test
    void invalidLimitsCannotDisableTheCheck() {
        assertThrows(IllegalArgumentException.class, () -> new AccuracyCheck.Limits(Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> new AccuracyCheck.Limits(0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new AccuracyCheck.Limits(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new AccuracyCheck.Limits(0, -1));
        assertThrows(IllegalArgumentException.class, () -> new AccuracyCheck.Limits(0, 1.1));
    }

    private JsonObject first() {
        return report.getAsJsonArray("results").get(0).getAsJsonObject();
    }

    private void save() throws Exception {
        Files.writeString(current, report.toString());
    }

    private AccuracyCheck.Result check() throws Exception {
        return AccuracyCheck.compare(reference, current, AccuracyCheck.Limits.defaults());
    }
}
