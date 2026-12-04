package com.amalitech.cannery.tally;

/** A shift log could not be tallied, so the night's totals would be incomplete. */
public class TallyFailedException extends RuntimeException {

    TallyFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}