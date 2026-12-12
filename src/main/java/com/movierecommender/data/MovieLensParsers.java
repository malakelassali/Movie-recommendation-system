package com.movierecommender.data;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Parsers for the four MovieLens 100K files. Rules, applied to every file:
 * <ul>
 *   <li>Files are read as ISO-8859-1 (that is how GroupLens ships u.item); this decoding never fails.</li>
 *   <li>Blank lines are skipped, but still counted, so reported line numbers match the file.</li>
 *   <li>Every field is whitespace-stripped; empty fields are kept (u.item has several).</li>
 *   <li>Any problem throws ImportException naming the file and line.</li>
 * </ul>
 */
public final class MovieLensParsers {

    public static final String GENRE_FILE = "u.genre";
    public static final String USER_FILE = "u.user";
    public static final String ITEM_FILE = "u.item";
    public static final String DATA_FILE = "u.data";

    private static final int MAX_GENRE_ID = 127;          // genres.genre_id is TINYINT
    private static final int MAX_GENRE_NAME_LENGTH = 50;  // genres.name VARCHAR(50)
    private static final int MAX_TITLE_LENGTH = 255;      // movies.title VARCHAR(255)
    private static final int FIXED_ITEM_FIELDS = 5;       // id, title, release date, video date, URL
    private static final long MAX_TIMESTAMP = 4_102_444_800L; // 2100-01-01 UTC
    private static final Set<String> MONTHS =
            Set.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");

    /** u.genre line: name|id */
    public record GenreRow(int id, String name) {
    }

    /** u.user line: id|age|gender|occupation|zip. Parsed and validated; only the id is stored. */
    public record UserRow(int id, int age, String gender, String occupation, String zip) {
    }

    /** u.item line. genreIds are the genres whose flag is 1; releaseYear is empty when the date is empty. */
    public record MovieRow(int id, String title, OptionalInt releaseYear, List<Integer> genreIds) {
    }

    /** u.data line; ratedAt is the Unix timestamp converted to UTC. */
    public record RatingRow(int userId, int movieId, int stars, LocalDateTime ratedAt) {
    }

    private MovieLensParsers() {
    }

    // ---- u.genre ----------------------------------------------------------------------------

    public static List<GenreRow> parseGenres(Path file) {
        return fromFile(file, reader -> parseGenres(reader, fileName(file)));
    }

    public static List<GenreRow> parseGenres(Reader reader, String fileName) {
        List<GenreRow> rows = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        forEachLine(reader, fileName, (lineNo, line) -> {
            String[] f = fields(line, "\\|", "'|'", 2, fileName, lineNo);
            String name = f[0];
            if (name.isEmpty()) {
                throw new ImportException(fileName, lineNo, "genre name is empty");
            }
            if (name.length() > MAX_GENRE_NAME_LENGTH) {
                throw new ImportException(fileName, lineNo, "genre name is longer than " + MAX_GENRE_NAME_LENGTH + " characters");
            }
            int id = integer(f[1], "genre id", fileName, lineNo);
            if (id < 0 || id > MAX_GENRE_ID) {
                throw new ImportException(fileName, lineNo, "genre id must be between 0 and " + MAX_GENRE_ID + " but was " + id);
            }
            if (!ids.add(id)) {
                throw new ImportException(fileName, lineNo, "duplicate genre id " + id);
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new ImportException(fileName, lineNo, "duplicate genre name '" + name + "'");
            }
            rows.add(new GenreRow(id, name));
        });
        if (rows.isEmpty()) {
            throw new ImportException(fileName, 0, "no genres found");
        }
        rows.sort(Comparator.comparingInt(GenreRow::id));
        return rows;
    }

    // ---- u.user -----------------------------------------------------------------------------

    public static List<UserRow> parseUsers(Path file) {
        return fromFile(file, reader -> parseUsers(reader, fileName(file)));
    }

    public static List<UserRow> parseUsers(Reader reader, String fileName) {
        List<UserRow> rows = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        forEachLine(reader, fileName, (lineNo, line) -> {
            String[] f = fields(line, "\\|", "'|'", 5, fileName, lineNo);
            int id = integer(f[0], "user id", fileName, lineNo);
            if (id < 1) {
                throw new ImportException(fileName, lineNo, "user id must be positive but was " + id);
            }
            int age = integer(f[1], "age", fileName, lineNo);
            if (age < 1 || age > 120) {
                throw new ImportException(fileName, lineNo, "age must be between 1 and 120 but was " + age);
            }
            String gender = f[2];
            if (!gender.equals("M") && !gender.equals("F")) {
                throw new ImportException(fileName, lineNo, "gender must be M or F but was '" + gender + "'");
            }
            if (!ids.add(id)) {
                throw new ImportException(fileName, lineNo, "duplicate user id " + id);
            }
            rows.add(new UserRow(id, age, gender, f[3], f[4]));
        });
        if (rows.isEmpty()) {
            throw new ImportException(fileName, 0, "no users found");
        }
        return rows;
    }

    // ---- u.item -----------------------------------------------------------------------------

    public static List<MovieRow> parseMovies(Path file, List<GenreRow> genres) {
        return fromFile(file, reader -> parseMovies(reader, fileName(file), genres));
    }

    /**
     * Flag column i (after the five fixed fields) belongs to the i-th genre of u.genre, ordered by id.
     * The video release date and IMDb URL are read but not stored.
     */
    public static List<MovieRow> parseMovies(Reader reader, String fileName, List<GenreRow> genres) {
        int expectedFields = FIXED_ITEM_FIELDS + genres.size();
        List<MovieRow> rows = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        forEachLine(reader, fileName, (lineNo, line) -> {
            String[] f = line.split("\\|", -1);
            if (f.length != expectedFields) {
                throw new ImportException(fileName, lineNo, "expected " + expectedFields + " fields ("
                        + FIXED_ITEM_FIELDS + " + " + genres.size() + " genre flags) separated by '|' but found " + f.length);
            }
            for (int i = 0; i < f.length; i++) {
                f[i] = f[i].strip();
            }
            int id = integer(f[0], "movie id", fileName, lineNo);
            if (id < 1) {
                throw new ImportException(fileName, lineNo, "movie id must be positive but was " + id);
            }
            String title = f[1];
            if (title.isEmpty()) {
                throw new ImportException(fileName, lineNo, "title is empty");
            }
            if (title.length() > MAX_TITLE_LENGTH) {
                throw new ImportException(fileName, lineNo, "title is longer than " + MAX_TITLE_LENGTH + " characters");
            }
            OptionalInt year = releaseYear(f[2], fileName, lineNo);

            List<Integer> genreIds = new ArrayList<>();
            for (int i = 0; i < genres.size(); i++) {
                String flag = f[FIXED_ITEM_FIELDS + i];
                if (flag.equals("1")) {
                    genreIds.add(genres.get(i).id());
                } else if (!flag.equals("0")) {
                    throw new ImportException(fileName, lineNo, "flag for genre '" + genres.get(i).name()
                            + "' must be 0 or 1 but was '" + flag + "'");
                }
            }
            if (!ids.add(id)) {
                throw new ImportException(fileName, lineNo, "duplicate movie id " + id);
            }
            rows.add(new MovieRow(id, title, year, List.copyOf(genreIds)));
        });
        if (rows.isEmpty()) {
            throw new ImportException(fileName, 0, "no movies found");
        }
        return rows;
    }

    /** Release dates look like 01-Jan-1995. An empty date means unknown (movie 267), not an error. */
    private static OptionalInt releaseYear(String text, String fileName, int lineNo) {
        if (text.isEmpty()) {
            return OptionalInt.empty();
        }
        String[] parts = text.split("-", -1);
        if (parts.length != 3 || !MONTHS.contains(parts[1].toLowerCase(Locale.ROOT))) {
            throw new ImportException(fileName, lineNo, "release date must look like 01-Jan-1995 but was '" + text + "'");
        }
        int day = integer(parts[0], "release date day", fileName, lineNo);
        int year = integer(parts[2], "release date year", fileName, lineNo);
        if (day < 1 || day > 31 || year < 1800 || year > 2100) {
            throw new ImportException(fileName, lineNo, "release date is out of range: '" + text + "'");
        }
        return OptionalInt.of(year);
    }

    // ---- u.data -----------------------------------------------------------------------------

    public static List<RatingRow> parseRatings(Path file, Set<Integer> userIds, Set<Integer> movieIds) {
        return fromFile(file, reader -> parseRatings(reader, fileName(file), userIds, movieIds));
    }

    /** Tab-separated: user, movie, rating, Unix timestamp. Users and movies must exist in the other files. */
    public static List<RatingRow> parseRatings(Reader reader, String fileName, Set<Integer> userIds, Set<Integer> movieIds) {
        List<RatingRow> rows = new ArrayList<>();
        Set<Long> pairs = new HashSet<>();
        forEachLine(reader, fileName, (lineNo, line) -> {
            String[] f = fields(line, "\t", "tabs", 4, fileName, lineNo);
            int userId = integer(f[0], "user id", fileName, lineNo);
            int movieId = integer(f[1], "movie id", fileName, lineNo);
            int stars = integer(f[2], "rating", fileName, lineNo);
            long seconds = longValue(f[3], "timestamp", fileName, lineNo);
            if (!userIds.contains(userId)) {
                throw new ImportException(fileName, lineNo, "unknown user " + userId + " (not in " + USER_FILE + ")");
            }
            if (!movieIds.contains(movieId)) {
                throw new ImportException(fileName, lineNo, "unknown movie " + movieId + " (not in " + ITEM_FILE + ")");
            }
            if (stars < 1 || stars > 5) {
                throw new ImportException(fileName, lineNo, "rating must be between 1 and 5 but was " + stars);
            }
            if (seconds < 0 || seconds > MAX_TIMESTAMP) {
                throw new ImportException(fileName, lineNo, "timestamp is out of range: " + seconds);
            }
            long pair = ((long) userId << 32) | (movieId & 0xFFFFFFFFL);
            if (!pairs.add(pair)) {
                throw new ImportException(fileName, lineNo, "user " + userId + " rated movie " + movieId + " more than once");
            }
            rows.add(new RatingRow(userId, movieId, stars, LocalDateTime.ofEpochSecond(seconds, 0, ZoneOffset.UTC)));
        });
        if (rows.isEmpty()) {
            throw new ImportException(fileName, 0, "no ratings found");
        }
        return rows;
    }

    // ---- helpers ----------------------------------------------------------------------------

    @FunctionalInterface
    private interface LineHandler {
        void accept(int lineNumber, String line);
    }

    @FunctionalInterface
    private interface ReaderFunction<T> {
        T apply(Reader reader);
    }

    private static String fileName(Path file) {
        return file.getFileName().toString();
    }

    private static <T> T fromFile(Path file, ReaderFunction<T> parser) {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            return parser.apply(reader);
        } catch (IOException e) {
            throw new ImportException(fileName(file), 0, "could not read file: " + e.getMessage(), e);
        }
    }

    private static void forEachLine(Reader reader, String fileName, LineHandler handler) {
        BufferedReader in = new BufferedReader(reader);
        try {
            String line;
            int lineNo = 0;
            while ((line = in.readLine()) != null) {
                lineNo++;
                if (!line.isBlank()) {
                    handler.accept(lineNo, line);
                }
            }
        } catch (IOException e) {
            throw new ImportException(fileName, 0, "could not read file: " + e.getMessage(), e);
        }
    }

    private static String[] fields(String line, String regex, String separatorName, int expected,
                                   String fileName, int lineNo) {
        String[] parts = line.split(regex, -1);
        if (parts.length != expected) {
            throw new ImportException(fileName, lineNo, "expected " + expected + " fields separated by "
                    + separatorName + " but found " + parts.length);
        }
        for (int i = 0; i < parts.length; i++) {
            parts[i] = parts[i].strip();
        }
        return parts;
    }

    private static int integer(String text, String what, String fileName, int lineNo) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new ImportException(fileName, lineNo, what + " must be a whole number but was '" + text + "'");
        }
    }

    private static long longValue(String text, String what, String fileName, int lineNo) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new ImportException(fileName, lineNo, what + " must be a whole number but was '" + text + "'");
        }
    }
}
