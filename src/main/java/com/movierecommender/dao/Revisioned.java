package com.movierecommender.dao;

public record Revisioned<T>(long ratingsRevision, T value) {
}
