package org.university.judge.api.submission.application;

/** Raised before any upload is processed when a student or source address submits too often. */
public class SubmissionRateLimitException extends RuntimeException {
    private final long retryAfterSeconds;

    public SubmissionRateLimitException(long retryAfterSeconds) {
        super("Too many submissions. Try again later.");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
