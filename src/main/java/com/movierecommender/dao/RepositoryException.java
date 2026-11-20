package com.movierecommender.dao;

/** Single exception boundary: SQL errors never leak past the dao package. */
public class RepositoryException extends RuntimeException {
    public RepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}