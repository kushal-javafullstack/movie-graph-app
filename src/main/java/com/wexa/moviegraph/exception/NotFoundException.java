package com.wexa.moviegraph.exception;

/** Thrown when a requested actor, movie, or path does not exist in the graph. */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
