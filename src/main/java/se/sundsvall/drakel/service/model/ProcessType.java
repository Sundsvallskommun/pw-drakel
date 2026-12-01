package se.sundsvall.drakel.service.model;

import java.util.Arrays;
import java.util.Optional;

/** The processes an errand can start. Each key must match the id of the process in its bpmn model. */
public enum ProcessType {

	RENEWAL("rakel-ekonomiskt-bistand", true),
	NEW_APPLICATION("rakel-ekonomiskt-bistand-nyansokan", false),
	SUPPLEMENTARY_APPLICATION("rakel-ekonomiskt-bistand-tillaggsansokan", false);

	private final String key;
	private final boolean readsSsbtekWindow;

	ProcessType(final String key, final boolean readsSsbtekWindow) {
		this.key = key;
		this.readsSsbtekWindow = readsSsbtekWindow;
	}

	public static Optional<ProcessType> fromKey(final String key) {
		return Arrays.stream(values())
			.filter(process -> process.key.equals(key))
			.findFirst();
	}

	public String getKey() {
		return key;
	}

	/** Whether the process prepares the income basis, and so needs the SSBTEK window, fromDate and toDate, at start. */
	public boolean isReadingSsbtekWindow() {
		return readsSsbtekWindow;
	}
}
