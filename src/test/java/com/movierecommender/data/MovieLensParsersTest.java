package com.movierecommender.data;

import com.movierecommender.data.MovieLensParsers.GenreRow;
import com.movierecommender.data.MovieLensParsers.MovieRow;
import com.movierecommender.data.MovieLensParsers.RatingRow;
import com.movierecommender.data.MovieLensParsers.UserRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain unit tests: no database, no files except one temp file for the encoding test. */
class MovieLensParsersTest {

    private static final List<GenreRow> GENRES =
            List.of(new GenreRow(0, "unknown"), new GenreRow(1, "Action"), new GenreRow(2, "Comedy"));

    @TempDir
    Path dir;

    private static StringReader text(String content) {
        return new StringReader(content);
    }

    private static ImportException failure(Supplier<?> parse) {
        return assertThrows(ImportException.class, parse::get);
    }

    // ---- u.genre ----

    @Test
    void genresAreSortedByIdAndBlankLinesIgnored() {
        List<GenreRow> rows = MovieLensParsers.parseGenres(text("Action|1\nunknown|0\n\n"), "u.genre");

        assertEquals(List.of(new GenreRow(0, "unknown"), new GenreRow(1, "Action")), rows);
    }

    @Test
    void duplicateGenreIdNamesFileAndLine() {
        ImportException e = failure(() -> MovieLensParsers.parseGenres(text("unknown|0\nAction|0\n"), "u.genre"));

        assertEquals("u.genre", e.file());
        assertEquals(2, e.line());
        assertTrue(e.getMessage().startsWith("u.genre line 2: "));
    }

    @Test
    void genreLineWithWrongFieldCountIsRejected() {
        ImportException e = failure(() -> MovieLensParsers.parseGenres(text("Action\n"), "u.genre"));

        assertEquals(1, e.line());
    }

    @Test
    void emptyGenreFileIsRejectedAsAWhole() {
        ImportException e = failure(() -> MovieLensParsers.parseGenres(text("\n\n"), "u.genre"));

        assertEquals(0, e.line());
        assertEquals("u.genre: no genres found", e.getMessage());
    }

    // ---- u.user ----

    @Test
    void usersAreParsed() {
        List<UserRow> rows = MovieLensParsers.parseUsers(
                text("1|24|M|technician|85711\n2|53|F|other|94043\n"), "u.user");

        assertEquals(List.of(new UserRow(1, 24, "M", "technician", "85711"),
                new UserRow(2, 53, "F", "other", "94043")), rows);
    }

    @Test
    void invalidUserLinesAreReportedWithTheirLine() {
        assertEquals(2, failure(() -> MovieLensParsers.parseUsers(
                text("1|24|M|technician|85711\n2|53|X|other|94043\n"), "u.user")).line());
        assertEquals(1, failure(() -> MovieLensParsers.parseUsers(text("abc|24|M|x|1\n"), "u.user")).line());
        assertEquals(1, failure(() -> MovieLensParsers.parseUsers(text("1|24|M|technician\n"), "u.user")).line());
        assertEquals(2, failure(() -> MovieLensParsers.parseUsers(
                text("1|24|M|a|1\n1|30|F|b|2\n"), "u.user")).line());
    }

    // ---- u.item ----

    @Test
    void movieFlagsAreMappedToGenreIdsAndEmptyFieldsAreKept() {
        List<MovieRow> rows = MovieLensParsers.parseMovies(
                text("1|Toy Story (1995)|01-Jan-1995||http://us.imdb.com/x|0|0|1\n"), "u.item", GENRES);

        assertEquals(List.of(new MovieRow(1, "Toy Story (1995)", OptionalInt.of(1995), List.of(2))), rows);
    }

    @Test
    void emptyReleaseDateMeansUnknownYearNotAnError() {
        List<MovieRow> rows = MovieLensParsers.parseMovies(text("2|unknown||||1|0|0\n"), "u.item", GENRES);

        assertEquals(OptionalInt.empty(), rows.get(0).releaseYear());
        assertEquals(List.of(0), rows.get(0).genreIds());
    }

    @Test
    void wrongFieldCountExplainsWhatWasExpected() {
        ImportException e = failure(() -> MovieLensParsers.parseMovies(
                text("1|Toy Story (1995)|01-Jan-1995||x|0|1\n"), "u.item", GENRES));

        assertEquals(1, e.line());
        assertTrue(e.getMessage().contains("expected 8 fields"), e.getMessage());
    }

    @Test
    void invalidFlagDateAndDuplicateIdAreRejected() {
        assertEquals(1, failure(() -> MovieLensParsers.parseMovies(
                text("1|T (1995)|01-Jan-1995||x|0|2|1\n"), "u.item", GENRES)).line());
        assertEquals(1, failure(() -> MovieLensParsers.parseMovies(
                text("1|T (1995)|1995-01-01||x|0|0|1\n"), "u.item", GENRES)).line());
        assertEquals(2, failure(() -> MovieLensParsers.parseMovies(
                text("1|A|01-Jan-1995||x|0|0|1\n1|B|01-Jan-1995||x|0|1|0\n"), "u.item", GENRES)).line());
    }

    @Test
    void accentedTitlesAreReadAsIso88591() throws IOException {
        Path file = dir.resolve("u.item");
        Files.writeString(file, "1|Mis\u00e9rables, Les (1995)|01-Jan-1995||x|0|0|1\n", StandardCharsets.ISO_8859_1);

        List<MovieRow> rows = MovieLensParsers.parseMovies(file, GENRES);

        assertEquals("Mis\u00e9rables, Les (1995)", rows.get(0).title());
    }

    // ---- u.data ----

    private static final Set<Integer> USERS = Set.of(1, 2);
    private static final Set<Integer> MOVIES = Set.of(1, 2, 3);

    @Test
    void ratingTimestampIsConvertedToUtc() {
        List<RatingRow> rows = MovieLensParsers.parseRatings(text("1\t1\t5\t881250949\n"), "u.data", USERS, MOVIES);

        assertEquals(List.of(new RatingRow(1, 1, 5, LocalDateTime.of(1997, 12, 4, 15, 55, 49))), rows);
    }

    @Test
    void blankLinesAreCountedSoLineNumbersMatchTheFile() {
        ImportException e = failure(() -> MovieLensParsers.parseRatings(
                text("1\t1\t5\t881250949\n\n1\t2\t6\t881250949\n"), "u.data", USERS, MOVIES));

        assertEquals("u.data", e.file());
        assertEquals(3, e.line());
        assertTrue(e.getMessage().contains("between 1 and 5"), e.getMessage());
    }

    @Test
    void unknownUserUnknownMovieAndDuplicatePairAreRejected() {
        assertTrue(failure(() -> MovieLensParsers.parseRatings(text("9\t1\t5\t1\n"), "u.data", USERS, MOVIES))
                .getMessage().contains("unknown user 9"));
        assertTrue(failure(() -> MovieLensParsers.parseRatings(text("1\t9\t5\t1\n"), "u.data", USERS, MOVIES))
                .getMessage().contains("unknown movie 9"));
        assertEquals(2, failure(() -> MovieLensParsers.parseRatings(
                text("1\t1\t5\t1\n1\t1\t4\t2\n"), "u.data", USERS, MOVIES)).line());
    }

    @Test
    void malformedRatingLinesAreRejected() {
        assertEquals(1, failure(() -> MovieLensParsers.parseRatings(text("1 1 5 881250949\n"), "u.data", USERS, MOVIES)).line());
        assertEquals(1, failure(() -> MovieLensParsers.parseRatings(text("1\t1\t5\tsoon\n"), "u.data", USERS, MOVIES)).line());
        assertEquals(1, failure(() -> MovieLensParsers.parseRatings(text("1\t1\tfive\t1\n"), "u.data", USERS, MOVIES)).line());
    }
}
