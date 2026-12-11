package com.movierecommender.evaluation;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.domain.Rating;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public record ValidationSplit(RatingSnapshot training, List<Rating> validation) {
    public ValidationSplit {
        java.util.Objects.requireNonNull(training);
        validation= List.copyOf(validation);
    }

    /** Repeat the split with the same seed. */
    public static ValidationSplit create(List<Rating> outerTraining, double fraction, long seed) {
        if (!Double.isFinite(fraction) || fraction <= 0 || fraction >= 1 || outerTraining.size() < 2) {
            throw new IllegalArgumentException("Validation needs at least two ratings and a fraction between zero and one");
        }
        var shuffled= new ArrayList<>(RatingSnapshot.from(0, outerTraining).ratings());
        Collections.shuffle(shuffled, new Random(seed));
        int count= Math.max(1, Math.min(shuffled.size() - 1, (int) Math.floor(shuffled.size() * fraction)));
        var validation= RatingSnapshot.from(0, shuffled.subList(0, count)).ratings();
        return new ValidationSplit(EvaluationDataset.snapshot(shuffled.subList(count, shuffled.size())), validation);
    }
}
