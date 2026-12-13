package com.movierecommender.dao;

import com.movierecommender.dao.MovieMetadataRepository.MovieMetadata;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MovieMetadataRepositoryIT extends RepositoryTestBase {

    private static final String POSTER = "https://image.tmdb.org/t/p/w500/abc.jpg";

    private MovieMetadataRepository metadata() {
        return new JdbcMovieMetadataRepository(database);
    }

    @Test
    void movieWithoutLookupHasEmptyMetadata() {
        assertEquals(Optional.of(new MovieMetadata(1, OptionalInt.empty(), Optional.empty())), metadata().find(1));
    }

    @Test
    void unknownMovieHasNoMetadataRecord() {
        assertEquals(Optional.empty(), metadata().find(999));
    }

    @Test
    void savedMetadataCanBeReadBack() {
        metadata().save(1, 862, POSTER);

        assertEquals(Optional.of(new MovieMetadata(1, OptionalInt.of(862), Optional.of(POSTER))), metadata().find(1));
    }

    @Test
    void providerIdCanBeSavedWithoutAPoster() {
        metadata().save(2, 100, null);

        assertEquals(Optional.of(new MovieMetadata(2, OptionalInt.of(100), Optional.empty())), metadata().find(2));
    }

    @Test
    void savingAgainOverwritesAndSavingIdenticalValuesIsFine() {
        metadata().save(1, 862, POSTER);
        metadata().save(1, 862, POSTER);               // unchanged row: must not be mistaken for "movie missing"
        metadata().save(1, 863, null);

        assertEquals(Optional.of(new MovieMetadata(1, OptionalInt.of(863), Optional.empty())), metadata().find(1));
    }

    @Test
    void movieLensIdsAreNeverChangedByProviderIds() throws SQLException {
        metadata().save(1, 6, POSTER); // TMDB id 6 is not MovieLens movie 6

        assertEquals("Alpha Run", text("SELECT title FROM movies WHERE movie_id = 1"));
        assertEquals("Zeta Night", text("SELECT title FROM movies WHERE movie_id = 6"));
        assertEquals(OptionalInt.empty(), metadata().find(6).orElseThrow().tmdbId());
        assertEquals(6, scalar("SELECT COUNT(*) FROM movies"));
    }

    @Test
    void unknownMovieIsReportedAndNothingIsWritten() throws SQLException {
        assertThrows(RepositoryException.class, () -> metadata().save(999, 862, POSTER));

        assertEquals(0, scalar("SELECT COUNT(*) FROM movies WHERE tmdb_id IS NOT NULL"));
    }

    @Test
    void invalidIdsAndUrlsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, 0, POSTER));
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, -5, POSTER));
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, 862, "  "));
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, 862, "ftp://host/poster.jpg"));
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, 862, "not a url"));
        assertThrows(IllegalArgumentException.class, () -> metadata().save(1, 862, "https://x/" + "a".repeat(600)));
    }

    @Test
    void metadataSurvivesANewDatabaseInstance() {
        metadata().save(3, 77, POSTER);

        Database restarted = new Database(new DbConfig(testDb.url(), testDb.user(), testDb.password()));

        assertEquals(OptionalInt.of(77), new JdbcMovieMetadataRepository(restarted).find(3).orElseThrow().tmdbId());
    }
}
