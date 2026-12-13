package com.movierecommender.evaluation;

import java.nio.file.Path;

public final class AccuracyCheckCli {
    private AccuracyCheckCli() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2 && args.length != 4) {
            throw new IllegalArgumentException("Usage: AccuracyCheckCli <reference.json> <current.json> [RMSE increase precision drop]");
        }
        var limits= args.length == 4
                ? new AccuracyCheck.Limits(Double.parseDouble(args[2]), Double.parseDouble(args[3]))
                : AccuracyCheck.Limits.defaults();
        var result= AccuracyCheck.compare(Path.of(args[0]), Path.of(args[1]), limits);
        if (!result.passed()) {
            throw new IllegalStateException("Accuracy check failed:\n" + String.join("\n", result.failures()));
        }
        System.out.println("Accuracy check passed for all six methods.");
    }
}
