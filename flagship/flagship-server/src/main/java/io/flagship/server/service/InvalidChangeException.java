package io.flagship.server.service;

import java.util.List;

/** The submitted content failed validation; carries every problem found. */
public class InvalidChangeException extends RuntimeException {
    private final List<String> errors;

    public InvalidChangeException(List<String> errors) {
        super(String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public InvalidChangeException(String error) {
        this(List.of(error));
    }

    public List<String> getErrors() {
        return errors;
    }
}
