package com.movierecommender.data;

import java.time.Duration;

/**
 * Result of an import run. When alreadyImported is true nothing was changed and the counts are what
 * the database currently holds.
 */
public record ImportSummary(String checksum, boolean alreadyImported, int genres, int users, int movies, int movieGenreLinks, int ratings, Duration elapsed) {
}
