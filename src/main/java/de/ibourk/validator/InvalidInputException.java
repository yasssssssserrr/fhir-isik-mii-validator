package de.ibourk.validator;

/** The request cannot be validated at all (unparseable JSON, unknown profile), as opposed to a failing validation. */
public class InvalidInputException extends RuntimeException {

    public InvalidInputException(String message) {
        super(message);
    }
}
