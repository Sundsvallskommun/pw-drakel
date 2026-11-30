package se.sundsvall.drakel.exception;

public class NonRetryableException extends RuntimeException {

	public NonRetryableException(final String message) {
		super(message);
	}
}
