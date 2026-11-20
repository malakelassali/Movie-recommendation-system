package com.movierecommender.dao;

import java.util.List;

public record Page<T>(List<T> items, int page, int size, long totalItems) {
    public Page {
        items = List.copyOf(items);
    }
}