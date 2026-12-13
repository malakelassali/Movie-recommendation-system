package com.movierecommender.evaluation;

import com.movierecommender.domain.Rating;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static com.movierecommender.evaluation.EvaluationFixture.config;
import static org.junit.jupiter.api.Assertions.*;

class EvaluationDatasetTest {
    @TempDir Path directory;

    @Test
    void loadsTheMovieLensSplitAndHashesExactFileBytes() throws Exception {
        EvaluationFixture.writeFiles(directory);
        var loaded = MovieLensEvaluationLoader.load(directory);
        var expected = EvaluationFixture.dataset();
        assertEquals(expected.trainingRatings(), loaded.trainingRatings());
        assertEquals(expected.testRatings(), loaded.testRatings());
        assertEquals(expected.catalogueIds(), loaded.catalogueIds());
        byte[] bytes = Files.readAllBytes(directory.resolve("u1.base"));
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
                loaded.manifest().trainingSha256());
        assertEquals("raw-file-bytes", loaded.manifest().checksumFormat());
        assertNotEquals(loaded.manifest().trainingSha256(), loaded.manifest().testSha256());
    }

    @Test
    void malformedRatingLinesIdentifyTheSourceAndLineNumber() throws Exception {
        EvaluationFixture.writeFiles(directory);
        for (String invalid : List.of("1 3 6 100", "1 3 4 -1", "1 3 4 abc", "1 3 4", "0 3 4 100", "")) {
            Files.writeString(directory.resolve("u1.test"), "99\t1\t5\t100\n" + invalid + "\n");
            var error = assertThrows(IOException.class, () -> MovieLensEvaluationLoader.load(directory));
            assertTrue(error.getMessage().contains("u1.test:2:"), error.getMessage());
        }
        Files.writeString(directory.resolve("u1.test"), "99 1 5 100\n99 1 4 101\n");
        var duplicate = assertThrows(IOException.class, () -> MovieLensEvaluationLoader.load(directory));
        assertTrue(duplicate.getMessage().contains("u1.test:2: Duplicate"));
    }

    @Test
    void duplicateCatalogueIdsAndCrossSplitPairsAreRejected() throws Exception {
        EvaluationFixture.writeFiles(directory);
        Files.writeString(directory.resolve("u.item"), "1|Movie|\n1|Duplicate|\n");
        var error = assertThrows(IOException.class, () -> MovieLensEvaluationLoader.load(directory));
        assertTrue(error.getMessage().contains("u.item:2:"));
        EvaluationFixture.writeFiles(directory);
        Files.writeString(directory.resolve("u1.test"), "1 1 4 100\n");
        assertThrows(IllegalArgumentException.class, () -> MovieLensEvaluationLoader.load(directory));
    }

    @Test
    void splitHashesAndRevisionsAreBasedOnlyOnTheirOwnObservedPairs() {
        var dataset = EvaluationFixture.dataset();
        var split = ValidationSplit.create(dataset.trainingRatings(), .25, 7);
        assertNotEquals(EvaluationDataset.snapshot(dataset.trainingRatings()).revision(), split.training().revision());
        assertTrue(split.validation().stream().noneMatch(rating -> split.training()
                .ratingsByUser(rating.userId()).containsKey(rating.movieId())));
        assertThrows(UnsupportedOperationException.class, split.validation()::clear);
        assertThrows(UnsupportedOperationException.class, dataset.catalogueIds()::clear);
    }

    @Test
    void rejectsLeakingPairsMissingCatalogueMoviesAndInvalidConfigurations() {
        var source = EvaluationFixture.dataset();
        assertThrows(IllegalArgumentException.class, () -> EvaluationDataset.of(source.trainingRatings(),
                List.of(new Rating(1, 1, 1)), source.catalogueIds()));
        assertThrows(IllegalArgumentException.class, () -> EvaluationDataset.of(source.trainingRatings(),
                source.testRatings(), Set.of(1, 2, 3)));
        assertThrows(IllegalArgumentException.class, () -> new EvaluationConfig(0, 7, config().candidates()));
        assertThrows(IllegalArgumentException.class, () -> new EvaluationConfig(Double.NaN, 7, config().candidates()));
        assertThrows(IllegalArgumentException.class, () -> new EvaluationConfig(.2, 7, List.of(new AlgorithmConfig.Baseline(0))));
        assertThrows(IllegalArgumentException.class, () -> ValidationSplit.create(List.of(new Rating(1, 1, 3)), .2, 7));
    }
}
