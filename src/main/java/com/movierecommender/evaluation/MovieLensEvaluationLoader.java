package com.movierecommender.evaluation;

import com.movierecommender.domain.Rating;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Load evaluation files without using the database. */
public final class MovieLensEvaluationLoader {
    private MovieLensEvaluationLoader() {}

    public static EvaluationDataset load(Path directory) throws IOException {
        Path training= directory.resolve("u1.base");
        Path test= directory.resolve("u1.test");
        Path catalogue= directory.resolve("u.item");
        byte[] trainingBytes= Files.readAllBytes(training);
        byte[] testBytes= Files.readAllBytes(test);
        byte[] catalogueBytes= Files.readAllBytes(catalogue);
        return new EvaluationDataset(parseRatings(training, trainingBytes), parseRatings(test, testBytes),
                parseCatalogue(catalogue, catalogueBytes), new EvaluationDataset.Manifest(
                        training.toAbsolutePath().toString(), test.toAbsolutePath().toString(),
                        catalogue.toAbsolutePath().toString(), EvaluationDataset.sha256(trainingBytes),
                        EvaluationDataset.sha256(testBytes), EvaluationDataset.sha256(catalogueBytes), "raw-file-bytes"));
    }

    private static List<Rating> parseRatings(Path source, byte[] bytes) throws IOException {
        List<String> lines= new String(bytes, StandardCharsets.ISO_8859_1).lines().toList();
        var result= new ArrayList<Rating>();
        var pairs= new HashSet<Long>();
        for (int line= 0; line < lines.size(); line++) {
            try {
                String[] fields= lines.get(line).strip().split("\\s+");
                if (fields.length != 4) {
                    throw new IllegalArgumentException("Expected user, movie, stars and timestamp");
                }
                var rating= new Rating(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                        Integer.parseInt(fields[2]));
                if (Long.parseLong(fields[3]) < 0) {
                    throw new IllegalArgumentException("Timestamp must be nonnegative");
                }
                long key= ((long) rating.userId() << 32) | rating.movieId();
                if (!pairs.add(key)) {
                    throw new IllegalArgumentException("Duplicate user/movie pair");
                }
                result.add(rating);
            } catch (IllegalArgumentException exception) {
                throw invalid(source, line + 1, exception);
            }
        }
        return result;
    }

    private static Set<Integer> parseCatalogue(Path source, byte[] bytes) throws IOException {
        List<String> lines= new String(bytes, StandardCharsets.ISO_8859_1).lines().toList();
        var ids= new HashSet<Integer>();
        for (int line= 0; line < lines.size(); line++) {
            try {
                String[] fields= lines.get(line).split("\\|", -1);
                if (fields.length < 2 || fields[1].isBlank()) {
                    throw new IllegalArgumentException("Expected a movie ID and title");
                }
                int id= Integer.parseInt(fields[0]);
                if (id <= 0 || !ids.add(id)) {
                    throw new IllegalArgumentException("Movie IDs must be positive and distinct");
                }
            } catch (IllegalArgumentException exception) {
                throw invalid(source, line + 1, exception);
            }
        }
        return ids;
    }

    private static IOException invalid(Path source, int line, IllegalArgumentException cause) {
        return new IOException(source + ":" + line + ": " + cause.getMessage(), cause);
    }
}
