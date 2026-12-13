package com.movierecommender.dao;

import com.movierecommender.dao.SimilarityCacheRepository.CachedVersion;
import com.movierecommender.dao.SimilarityCacheRepository.Neighbour;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SimilarityCacheRepositoryIT extends RepositoryTestBase {

    private SimilarityCacheRepository cache() {
        return new JdbcSimilarityCacheRepository(database);
    }

    @Test
    void savedVersionIsLoadedWithNeighboursBestFirst() {
        cache().replaceActive("cosine", "k=2", 0, List.of(
                new Neighbour(1, 2, 0.5, 3), new Neighbour(1, 3, 0.9, 2), new Neighbour(2, 1, 0.5, 3)));

        CachedVersion version = cache().loadActive("cosine", "k=2").orElseThrow();

        assertEquals(0, version.snapshotRevision());
        assertEquals(List.of(new Neighbour(1, 3, 0.9, 2), new Neighbour(1, 2, 0.5, 3)), version.neighbours().get(1));
        assertEquals(List.of(new Neighbour(2, 1, 0.5, 3)), version.neighbours().get(2));
    }

    @Test
    void nothingIsActiveBeforeTheFirstBuild() {
        assertEquals(true, cache().loadActive("cosine", "k=2").isEmpty());
        assertEquals(OptionalLong.empty(), cache().activeRevision("cosine", "k=2"));
    }

    @Test
    void newVersionReplacesTheOldOne() throws SQLException {
        cache().replaceActive("cosine", "k=2", 0, List.of(new Neighbour(1, 2, 0.5, 3)));
        cache().replaceActive("cosine", "k=2", 0, List.of(new Neighbour(1, 3, 0.7, 2)));

        assertEquals(List.of(new Neighbour(1, 3, 0.7, 2)), cache().loadActive("cosine", "k=2").orElseThrow().neighbours().get(1));
        assertEquals(1, scalar("SELECT COUNT(*) FROM similarity_cache_versions"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM item_similarities"));
    }

    @Test
    void failedBuildKeepsTheOldVersionUsable() throws SQLException {
        cache().replaceActive("cosine", "k=2", 0, List.of(new Neighbour(1, 2, 0.5, 3)));

        assertThrows(RepositoryException.class, () -> cache().replaceActive("cosine", "k=2", 1,
                List.of(new Neighbour(1, 3, 0.7, 2), new Neighbour(1, 999, 0.4, 2)))); // movie 999 does not exist

        assertEquals(List.of(new Neighbour(1, 2, 0.5, 3)), cache().loadActive("cosine", "k=2").orElseThrow().neighbours().get(1));
        assertEquals(1, scalar("SELECT COUNT(*) FROM similarity_cache_versions"));
    }

    @Test
    void differentConfigurationsAreIndependent() {
        cache().replaceActive("cosine", "k=2", 0, List.of(new Neighbour(1, 2, 0.5, 3)));
        cache().replaceActive("cosine", "k=5", 0, List.of(new Neighbour(1, 3, 0.7, 2)));

        assertEquals(2, cache().loadActive("cosine", "k=2").orElseThrow().neighbours().get(1).get(0).neighbourId());
        assertEquals(3, cache().loadActive("cosine", "k=5").orElseThrow().neighbours().get(1).get(0).neighbourId());
    }

    @Test
    void onlyChangesAfterTheUsedRevisionStayPending() {
        JdbcRatingRepository ratings = new JdbcRatingRepository(database);
        ratings.upsert(1, 4, 3);
        ratings.upsert(1, 5, 3);
        ratings.upsert(1, 6, 3);
        assertEquals(3, cache().changesSinceCache());

        cache().replaceActive("cosine", "k=2", 2, List.of()); // built from a snapshot that had 2 of the 3 changes
        assertEquals(1, cache().changesSinceCache());
        assertEquals(OptionalLong.of(2), cache().activeRevision("cosine", "k=2"));

        cache().replaceActive("cosine", "k=2", 3, List.of());
        assertEquals(0, cache().changesSinceCache());
    }
}
