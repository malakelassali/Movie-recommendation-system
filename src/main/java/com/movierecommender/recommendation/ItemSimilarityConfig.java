package com.movierecommender.recommendation;

import com.movierecommender.recommendation.similarity.CosineSimilarity;
import com.movierecommender.recommendation.similarity.PearsonSimilarity;
import com.movierecommender.recommendation.similarity.Similarity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

public record ItemSimilarityConfig(Metric metric, int neighbourPoolSize, int minOverlap) {
    public ItemSimilarityConfig {
        Objects.requireNonNull(metric, "Metric must not be null");
        if (neighbourPoolSize <= 0 || minOverlap <= 0) {
            throw new IllegalArgumentException("Neighbour pool size and minimum overlap must be positive");
        }
    }

    public String fingerprint() {
        String configuration= "item-centred-v1|positive|" + metric.name()
                + "|" + neighbourPoolSize + "|" + minOverlap;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(configuration.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public enum Metric implements Similarity {
        COSINE(new CosineSimilarity()),
        PEARSON(new PearsonSimilarity());

        private final Similarity similarity;

        Metric(Similarity similarity) {
            this.similarity= similarity;
        }

        @Override
        public double calculate(Map<Integer, Double> left, Map<Integer, Double> right) {
            return similarity.calculate(left, right);
        }
    }
}
