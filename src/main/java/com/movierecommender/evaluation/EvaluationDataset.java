package com.movierecommender.evaluation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public record EvaluationDataset(List<Rating> trainingRatings, List<Rating> testRatings,
                                 Set<Integer> catalogueIds, Manifest manifest) {
    public EvaluationDataset {
        trainingRatings= RatingSnapshot.from(0, trainingRatings).ratings();
        testRatings= RatingSnapshot.from(0, testRatings).ratings();
        if (trainingRatings.size() < 2 || testRatings.isEmpty()) {
            throw new IllegalArgumentException("Evaluation requires at least two training ratings and one test rating");
        }
        Objects.requireNonNull(catalogueIds);
        if (catalogueIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalArgumentException("Catalogue IDs must be positive");
        }
        catalogueIds= Collections.unmodifiableSet(new TreeSet<>(catalogueIds));
        Objects.requireNonNull(manifest);
        var training= RatingSnapshot.from(0, trainingRatings);
        for (Rating rating : testRatings) {
            if (training.ratingsByUser(rating.userId()).containsKey(rating.movieId())) {
                throw new IllegalArgumentException("Outer training and test pairs must be disjoint");
            }
        }
        for (List<Rating> ratings : List.of(trainingRatings, testRatings)) {
            for (Rating rating : ratings) {
                if (!catalogueIds.contains(rating.movieId())) {
                    throw new IllegalArgumentException("Movie " + rating.movieId() + " is missing from the catalogue");
                }
            }
        }
    }

    public static EvaluationDataset of(List<Rating> training, List<Rating> test, Set<Integer> catalogue) {
        String catalogueText= new TreeSet<>(catalogue).stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining("\n"));
        return new EvaluationDataset(training, test, catalogue, new Manifest(
                "in-memory", "in-memory", "in-memory", checksum(training), checksum(test),
                sha256(catalogueText.getBytes(StandardCharsets.UTF_8)), "canonical-ratings-v1"));
    }

    /** Keep separate revisions for different rating sets. */
    public static RatingSnapshot snapshot(Collection<Rating> ratings) {
        long revision= ByteBuffer.wrap(HexFormat.of().parseHex(checksum(ratings))).getLong() & Long.MAX_VALUE;
        return RatingSnapshot.from(revision, ratings);
    }

    static String checksum(Collection<Rating> ratings) {
        StringBuilder canonical= new StringBuilder();
        for (Rating rating : RatingSnapshot.from(0, ratings).ratings()) {
            canonical.append(rating.userId()).append('\t').append(rating.movieId()).append('\t')
                    .append(rating.stars()).append('\n');
        }
        return sha256(canonical.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record Manifest(String trainingSource, String testSource, String catalogueSource,
                           String trainingSha256, String testSha256, String catalogueSha256,
                           String checksumFormat) {
        public Manifest {
            for (String value : List.of(trainingSource, testSource, catalogueSource,
                    trainingSha256, testSha256, catalogueSha256, checksumFormat)) {
                if (value.isBlank()) {
                    throw new IllegalArgumentException("Dataset manifest values must not be blank");
                }
            }
        }
    }
}
