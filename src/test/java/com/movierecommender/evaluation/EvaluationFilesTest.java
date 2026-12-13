package com.movierecommender.evaluation;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EvaluationFilesTest {
    @TempDir Path directory;

    @Test
    void jsonAndCsvContainTheSameMetricsAndReproducibilityMetadata() throws Exception {
        var report = new EvaluationRunner().run(EvaluationFixture.dataset(), EvaluationFixture.config(),
                "fixture,\"commit\"\nline", true);
        Path json = directory.resolve("nested/evaluation.json");
        Path csv = directory.resolve("nested/evaluation.csv");
        EvaluationExporter.writeJson(report, json);
        EvaluationExporter.writeCsv(report, csv);
        var parsed = JsonParser.parseString(Files.readString(json)).getAsJsonObject();
        assertEquals(report.commitId(), parsed.get("commitId").getAsString());
        assertEquals(6, parsed.getAsJsonArray("results").size());
        assertEquals("BASELINE", parsed.getAsJsonObject("config").getAsJsonArray("candidates")
                .get(0).getAsJsonObject().get("algorithm").getAsString());
        assertEquals(report.split().validationSha256(), parsed.getAsJsonObject("split")
                .get("validationSha256").getAsString());
        var rows = parseCsv(Files.readString(csv));
        var header = rows.getFirst();
        assertEquals(7, rows.size());
        for (int i = 0; i < report.results().size(); i++) {
            var result = report.results().get(i);
            var jsonResult = parsed.getAsJsonArray("results").get(i).getAsJsonObject();
            var row = rows.get(i + 1);
            assertEquals(header.size(), row.size());
            assertEquals(result.rmse(), jsonResult.get("rmse").getAsDouble());
            assertEquals(result.fallbackRate(), jsonResult.get("fallbackRate").getAsDouble());
            assertEquals(result.rmse(), Double.parseDouble(row.get(header.indexOf("rmse"))));
            assertEquals(result.fallbackRate(), Double.parseDouble(row.get(header.indexOf("fallback_rate"))));
            assertEquals(result.precisionAt10().orElseThrow(), Double.parseDouble(row.get(header.indexOf("precision_at_10"))));
            assertEquals(report.commitId(), row.get(header.indexOf("commit_id")));
            assertEquals(report.dataset().trainingSha256(), row.get(header.indexOf("training_sha256")));
            assertEquals(result.algorithm().name(), JsonParser.parseString(row.get(header.indexOf("selected_config")))
                    .getAsJsonObject().get("algorithm").getAsString());
        }
    }

    @Test
    void undefinedPrecisionExportsAsNullAndAnEmptyCsvCell() throws Exception {
        var original = EvaluationFixture.dataset();
        var dataset = EvaluationDataset.of(original.trainingRatings(), original.testRatings(), Set.of(1, 2, 3, 4, 5));
        var report = new EvaluationRunner().run(dataset, EvaluationFixture.config(), "fixture", false);
        var json = directory.resolve("evaluation.json");
        var csv = directory.resolve("evaluation.csv");
        EvaluationExporter.writeJson(report, json);
        EvaluationExporter.writeCsv(report, csv);
        var results = JsonParser.parseString(Files.readString(json)).getAsJsonObject().getAsJsonArray("results");
        assertTrue(results.get(0).getAsJsonObject().get("precisionAt10").isJsonNull());
        var rows = parseCsv(Files.readString(csv));
        assertEquals("", rows.get(1).get(rows.getFirst().indexOf("precision_at_10")));
    }

    @Test
    void cliWorkflowLoadsFitsAndWritesBothReports() throws Exception {
        EvaluationFixture.writeFiles(directory);
        var output = directory.resolve("output");
        var report = EvaluationCli.evaluate(directory, output, EvaluationFixture.config(), "fixture", false);
        assertEquals(6, report.results().size());
        assertTrue(Files.isRegularFile(output.resolve("evaluation.json")));
        assertEquals(7, parseCsv(Files.readString(output.resolve("evaluation.csv"))).size());
        assertThrows(IllegalArgumentException.class, () -> EvaluationCli.main(new String[0]));
    }

    private static List<List<String>> parseCsv(String contents) {
        var rows = new ArrayList<List<String>>();
        var row = new ArrayList<String>();
        var cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < contents.length(); i++) {
            char character = contents.charAt(i);
            if (character == '"') {
                if (quoted && i + 1 < contents.length() && contents.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (!quoted && (character == ',' || character == '\n')) {
                row.add(cell.toString());
                cell.setLength(0);
                if (character == '\n') {
                    rows.add(List.copyOf(row));
                    row.clear();
                }
            } else {
                cell.append(character);
            }
        }
        assertFalse(quoted);
        return rows;
    }
}
