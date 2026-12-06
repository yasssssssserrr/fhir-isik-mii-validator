package de.ibourk.validator;

/** The configured terminology server could not be reached or refused the request; the resource was not validated. */
public class TerminologyServerException extends RuntimeException {

    public TerminologyServerException(String message, Throwable cause) {
        super(message, cause);
    }
}
