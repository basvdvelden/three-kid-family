package nl.bas.tkf.domain;

/**
 * Thrown when a posted person contradicts a relation that is already stored.
 */
public class IntegrityViolationException extends RuntimeException {

    public IntegrityViolationException(String message) {
        super(message);
    }
}
