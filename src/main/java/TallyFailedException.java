/** A shift log could not be tallied, so the night's totals would be incomplete. */
class TallyFailedException extends RuntimeException {

    TallyFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
