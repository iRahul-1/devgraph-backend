package com.devgraph.exception;

/** Thrown when a requested graph node does not exist. Rendered as HTTP 404. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public static ResourceNotFoundException of(String type, String id) {
        return new ResourceNotFoundException(type + " '" + id + "' was not found.");
    }
}
