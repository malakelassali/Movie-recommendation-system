package com.movierecommender.data;

import com.movierecommender.dao.Database;
import com.movierecommender.domain.Rating;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Objects;

public final class JdbcRatingSnapshotLoader implements RatingSnapshotLoader {
    private final Database database;

    public JdbcRatingSnapshotLoader(Database database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public RatingSnapshot load() {
        return database.read("load recommendation ratings", connection -> {
            // A single InnoDB read sees the revision and ratings at the same instant.
            String sql = """
                    SELECT s.ratings_revision, r.user_id, r.movie_id, r.rating
                    FROM data_state s LEFT JOIN ratings r ON TRUE
                    WHERE s.id = 1
                    ORDER BY r.user_id, r.movie_id
                    """;
            try (var statement = connection.prepareStatement(sql);
                 var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Missing data_state row. Apply the database migrations.");
                }
                long revision = rows.getLong("ratings_revision");
                var ratings = new ArrayList<Rating>();
                do {
                    int user = rows.getInt("user_id");
                    if (!rows.wasNull()) {
                        ratings.add(new Rating(user, rows.getInt("movie_id"), rows.getInt("rating")));
                    }
                } while (rows.next());
                return RatingSnapshot.from(revision, ratings);
            }
        });
    }
}
