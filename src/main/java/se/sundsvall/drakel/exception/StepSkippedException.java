package se.sundsvall.drakel.exception;

public class StepSkippedException extends RuntimeException {

	public StepSkippedException(final String message) {
		super(message);
	}
}
