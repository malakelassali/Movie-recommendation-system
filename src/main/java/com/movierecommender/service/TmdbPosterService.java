package com.movierecommender.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.movierecommender.domain.Movie;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import java.util.concurrent.CompletableFuture;

public final class TmdbPosterService implements AutoCloseable {
    private static final String SEARCH_URL =
            "https://api.themoviedb.org/3/search/movie";

    private static final String IMAGE_URL =
            "https://image.tmdb.org/t/p/";

    private static final Pattern TITLE_YEAR = Pattern.compile("\\s*\\((\\d{4})\\)\\s*$");
    private static final Pattern ALTERNATE_TITLE = Pattern.compile("^(.+?)\\s*\\(([^()]+)\\)$");

    record Lookup(String title, OptionalInt year) {}

    private final String token;

    // Builder: configure the shared HTTP client.
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    public TmdbPosterService(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(
                    "TMDB_READ_TOKEN is not configured"
            );
        }

        this.token = token.strip();
    }

    public CompletableFuture<Optional<MovieMedia>> find(Movie movie) {
        Objects.requireNonNull(movie, "Movie must not be null");

        var lookups = lookupsFor(movie);
        var result = search(lookups.getFirst());

        for (var lookup : lookups.subList(1, lookups.size())) {
            result = result.thenCompose(match -> match.isPresent()
                    ? CompletableFuture.completedFuture(match)
                    : search(lookup));
        }
        return result;
    }

    static List<Lookup> lookupsFor(Movie movie) {
        String title = cleanTitle(movie.title());
        var suffix = TITLE_YEAR.matcher(movie.title());
        OptionalInt titleYear = suffix.find()
                ? OptionalInt.of(Integer.parseInt(suffix.group(1)))
                : movie.releaseYear();
        var lookups = new LinkedHashSet<Lookup>();
        lookups.add(new Lookup(title, movie.releaseYear()));
        lookups.add(new Lookup(title, titleYear));

        var alternate = ALTERNATE_TITLE.matcher(title);
        if (alternate.matches()) {
            for (int part : new int[]{2, 1}) {
                String alias = cleanTitle(alternate.group(part));
                if (!alias.isBlank()) {
                    lookups.add(new Lookup(alias, titleYear));
                    lookups.add(new Lookup(alias, movie.releaseYear()));
                }
            }
        }
        return List.copyOf(lookups);
    }

    private CompletableFuture<Optional<MovieMedia>> search(Lookup lookup) {
        String title = lookup.title();

        String query = URLEncoder.encode(
                title,
                StandardCharsets.UTF_8
        );

        String url = SEARCH_URL
                + "?query=" + query
                + "&include_adult=false"
                + "&language=en-US";

        if (lookup.year().isPresent()) {
            url += "&primary_release_year="
                    + lookup.year().getAsInt();
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();

        return client.sendAsync(
                request,
                HttpResponse.BodyHandlers.ofString()
        ).thenApply(response -> {
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "TMDB request failed with HTTP "
                                + response.statusCode()
                );
            }

            return selectMatch(lookup, response.body());
        });
    }

    private Optional<MovieMedia> selectMatch(
            Lookup lookup,
            String responseBody
    ) {
        JsonObject response = JsonParser.parseString(responseBody)
                .getAsJsonObject();

        // Avoid guessing when further pages could contain other matches.
        if (response.has("total_pages")
                && response.get("total_pages").getAsInt() > 1) {
            return Optional.empty();
        }

        var matches = new ArrayList<JsonObject>();

        for (JsonElement element : response.getAsJsonArray("results")) {
            JsonObject candidate = element.getAsJsonObject();

            boolean matchingTitle =
                    normalize(lookup.title()).equals(
                            normalize(text(candidate, "title"))
                    )
                            || normalize(lookup.title()).equals(
                            normalize(text(candidate, "original_title"))
                    );

            boolean matchingYear = lookup.year().isEmpty()
                    || text(candidate, "release_date").startsWith(
                    lookup.year().getAsInt() + "-"
            );

            if (matchingTitle && matchingYear) {
                matches.add(candidate);
            }
        }

        if (matches.size() != 1) {
            return Optional.empty();
        }

        JsonObject match = matches.getFirst();

        return Optional.of(new MovieMedia(
                match.get("id").getAsInt(),
                text(match, "overview"),
                imageUrl(match, "poster_path", "w500"),
                imageUrl(match, "backdrop_path", "w1280")
        ));
    }

    private static Optional<URI> imageUrl(
            JsonObject movie,
            String field,
            String size
    ) {
        String path = text(movie, field);

        if (path.isBlank()) {
            return Optional.empty();
        }

        return Optional.of(URI.create(IMAGE_URL + size + path));
    }

    private static String text(JsonObject object, String field) {
        JsonElement value = object.get(field);

        return value == null || value.isJsonNull()
                ? ""
                : value.getAsString();
    }

    private static String cleanTitle(String title) {
        String cleaned = title.replaceFirst(
                "\\s*\\(\\d{4}\\)\\s*$",
                ""
        ).strip();

        // MovieLens sometimes stores titles such as "Usual Suspects, The".
        return cleaned.replaceFirst(
                "(?i)^(.+),\\s*(The|An|A)$",
                "$2 $1"
        );
    }

    private static String normalize(String title) {
        return Normalizer.normalize(
                        title,
                        Normalizer.Form.NFD
                )
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    @Override
    public void close() {
        client.shutdownNow();
    }
}
