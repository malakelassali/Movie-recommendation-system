package com.movierecommender.evaluation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class EvaluationCli {
    private EvaluationCli() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3) {
            throw new IllegalArgumentException("Usage: EvaluationCli <ml-100k directory> <output directory> [split seed]");
        }
        var defaults= EvaluationConfig.defaults();
        var config= args.length == 3 ? new EvaluationConfig(defaults.validationFraction(),
                Long.parseLong(args[2]), defaults.candidates()) : defaults;
        String commit= git("rev-parse", "HEAD").strip();
        boolean dirty= !git("status", "--porcelain").isBlank();
        EvaluationReport report= evaluate(Path.of(args[0]), Path.of(args[1]), config, commit, dirty);
        for (EvaluationResult result : report.results()) {
            System.out.printf(Locale.ROOT, "%s: RMSE %.6f, precision@10 %s, fallback %.2f%%, eligible users %d%n",
                    result.algorithm(), result.rmse(), result.precisionAt10().isPresent()
                            ? String.format(Locale.ROOT, "%.6f", result.precisionAt10().orElseThrow()) : "undefined",
                    result.fallbackRate() * 100, result.eligibleUsers());
        }
        System.out.println("Reports: " + Path.of(args[1]).toAbsolutePath());
    }

    static EvaluationReport evaluate(Path input, Path output, EvaluationConfig config,
                                      String commitId, boolean dirty) throws IOException {
        var dataset= MovieLensEvaluationLoader.load(input);
        var report= new EvaluationRunner().run(dataset, config, commitId, dirty);
        EvaluationExporter.writeJson(report, output.resolve("evaluation.json"));
        EvaluationExporter.writeCsv(report, output.resolve("evaluation.csv"));
        return report;
    }

    private static String git(String... args) throws IOException, InterruptedException {
        var command= new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        var builder= new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("GIT_OPTIONAL_LOCKS", "0");
        Process process= builder.start();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                throw new IOException("Timed out reading Git provenance");
            }
            String result= new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                throw new IOException("Cannot read Git provenance: " + result.strip());
            }
            return result;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
