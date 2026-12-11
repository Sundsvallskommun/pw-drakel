package se.sundsvall.drakel.service.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProcessTypeTest {

	@Test
	void fromKeyFindsEachProcess() {
		assertThat(ProcessType.fromKey("rakel-ekonomiskt-bistand-ateransokan")).contains(ProcessType.RENEWAL);
		assertThat(ProcessType.fromKey("rakel-ekonomiskt-bistand-nyansokan")).contains(ProcessType.NEW_APPLICATION);
		assertThat(ProcessType.fromKey("rakel-ekonomiskt-bistand-tillaggsansokan")).contains(ProcessType.SUPPLEMENTARY_APPLICATION);
	}

	@Test
	void fromKeyIsEmptyForAnotherKey() {
		assertThat(ProcessType.fromKey("alcohol-serving")).isEmpty();
	}

	/** Only the renewal prepares the income basis, so only it needs the SSBTEK window. */
	@Test
	void needsTheSsbtekWindowOnlyForTheRenewal() {
		assertThat(ProcessType.RENEWAL.needsSsbtekWindow()).isTrue();
		assertThat(ProcessType.NEW_APPLICATION.needsSsbtekWindow()).isFalse();
		assertThat(ProcessType.SUPPLEMENTARY_APPLICATION.needsSsbtekWindow()).isFalse();
	}
}
