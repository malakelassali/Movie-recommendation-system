package com.movierecommender.evaluation;

import com.movierecommender.domain.Rating;
import com.movierecommender.recommendation.ItemSimilarityConfig;
import com.movierecommender.recommendation.TrainingConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class EvaluationFixture {
    private EvaluationFixture() {}

    static EvaluationDataset dataset() {
        return EvaluationDataset.of(List.of(
                new Rating(1, 1, 5), new Rating(1, 2, 1),
                new Rating(2, 1, 5), new Rating(2, 2, 1), new Rating(2, 3, 4),
                new Rating(3, 1, 1), new Rating(3, 2, 5), new Rating(3, 3, 2),
                new Rating(4, 1, 4), new Rating(4, 2, 2), new Rating(4, 3, 3)),
                List.of(new Rating(1, 3, 4), new Rating(2, 4, 5), new Rating(99, 1, 5),
                        new Rating(3, 4, 2), new Rating(4, 5, 3)),
                IntStream.rangeClosed(1, 16).boxed().collect(Collectors.toSet()));
    }

    static EvaluationConfig config() {
        return new EvaluationConfig(.25, 7, List.of(new AlgorithmConfig.Baseline(0),
                new AlgorithmConfig.UserBased(ItemSimilarityConfig.Metric.COSINE, 2, 2, 0),
                new AlgorithmConfig.UserBased(ItemSimilarityConfig.Metric.PEARSON, 2, 2, 0),
                new AlgorithmConfig.ItemBased(new ItemSimilarityConfig(ItemSimilarityConfig.Metric.COSINE, 10, 2), 2, 0),
                new AlgorithmConfig.ItemBased(new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 10, 2), 2, 0),
                new AlgorithmConfig.MatrixFactorization(new TrainingConfig(2, .02, .01, 8, 7, 0))));
    }

    static void writeFiles(Path directory) throws IOException {
        var dataset = dataset();
        Files.writeString(directory.resolve("u1.base"), ratings(dataset.trainingRatings()));
        Files.writeString(directory.resolve("u1.test"), ratings(dataset.testRatings()));
        Files.writeString(directory.resolve("u.item"), dataset.catalogueIds().stream()
                .map(id -> id + "|Movié " + id + "|01-Jan-1995||\n").collect(java.util.stream.Collectors.joining()),
                StandardCharsets.ISO_8859_1);
    }

    private static String ratings(List<Rating> ratings) {
        return ratings.stream().map(rating -> rating.userId() + "\t" + rating.movieId() + "\t"
                + rating.stars() + "\t100\n").collect(java.util.stream.Collectors.joining());
    }
}
