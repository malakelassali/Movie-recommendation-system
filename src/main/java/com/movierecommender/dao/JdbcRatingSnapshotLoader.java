package com.movierecommender.dao;

import com.movierecommender.data.RatingSnapshot;
import com.movierecommender.data.RatingSnapshotLoader;
import com.movierecommender.domain.Rating;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class JdbcRatingSnapshotLoader implements RatingSnapshotLoader {

    private final Database database;

    public JdbcRatingSnapshotLoader(Database database) {
        this.database = database;
    }

    @Override
    public RatingSnapshot load() {
        // The revision is read first, inside the same snapshot as the ratings, so the two always match.
        return database.inSnapshot("load ratings", connection -> {
            try (Statement statement = connection.createStatement()) {
                long revision;
                try (ResultSet rows = statement.executeQuery("SELECT ratings_revision FROM data_state WHERE id = 1")) {
                    rows.next();
                    revision = rows.getLong(1);
                }
                List<Rating> ratings = new ArrayList<>();
                try (ResultSet rows = statement.executeQuery("SELECT user_id, movie_id, rating FROM ratings")) {
                    while (rows.next()) {
                        ratings.add(new Rating(rows.getInt(1), rows.getInt(2), rows.getInt(3)));
                    }
                }
                return RatingSnapshot.from(revision, ratings);
            }
        });
    }
}
