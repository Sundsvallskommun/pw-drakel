package se.sundsvall.drakel.integration.operaton;

import generated.se.sundsvall.operaton.ProcessDefinitionDiagramDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.dept44.exception.ClientProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@ExtendWith(MockitoExtension.class)
class ProcessModelCacheTest {

	private static final String DEFINITION_ID = "rakel-ekonomiskt-bistand-nyansokan:1:3c3755ad-b1a7-11f1-af7f-7aca4f79b75a";
	// Mirrors ProcessModelCache.MAX_MODELS, which is private
	private static final int MAX_MODELS = 100;

	@Mock
	private OperatonClient operatonClientMock;

	@InjectMocks
	private ProcessModelCache processModelCache;

	private String modelXml;

	@BeforeEach
	void setUp() throws IOException {
		try (var model = getClass().getResourceAsStream("/processmodels/rakel-ekonomiskt-bistand-nyansokan.bpmn")) {
			modelXml = new String(model.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@Test
	void readsTheNameOfACatchEventAndOfAStep() {
		when(operatonClientMock.getProcessDefinitionXml(DEFINITION_ID)).thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml(modelXml));

		assertThat(processModelCache.getActivityName(DEFINITION_ID, "handlaggare_decision")).isEqualTo("Caseworker decision");
		assertThat(processModelCache.getActivityName(DEFINITION_ID, "close_errand")).isEqualTo("Close errand");
	}

	@Test
	void answersNullForAnUnknownActivity() {
		when(operatonClientMock.getProcessDefinitionXml(DEFINITION_ID)).thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml(modelXml));

		assertThat(processModelCache.getActivityName(DEFINITION_ID, "no_such_activity")).isNull();
	}

	@Test
	void readsADefinitionOnce() {
		when(operatonClientMock.getProcessDefinitionXml(DEFINITION_ID)).thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml(modelXml));

		processModelCache.getActivityName(DEFINITION_ID, "close_errand");
		final var second = processModelCache.getActivityName(DEFINITION_ID, "handlaggare_decision");

		assertThat(second).isEqualTo("Caseworker decision");
		verify(operatonClientMock).getProcessDefinitionXml(DEFINITION_ID);
		verifyNoMoreInteractions(operatonClientMock);
	}

	@Test
	void triesAgainAfterAFailedLookup() {
		when(operatonClientMock.getProcessDefinitionXml(DEFINITION_ID))
			.thenThrow(new ClientProblem(BAD_GATEWAY, "Operaton is down"))
			.thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml(modelXml));

		assertThat(processModelCache.getActivityName(DEFINITION_ID, "handlaggare_decision")).isNull();
		assertThat(processModelCache.getActivityName(DEFINITION_ID, "handlaggare_decision")).isEqualTo("Caseworker decision");

		verify(operatonClientMock, times(2)).getProcessDefinitionXml(DEFINITION_ID);
	}

	/** The map is bounded, so a pod outliving a hundred deployed versions does not hold them all. */
	@Test
	void readsADefinitionAgainOnceTheCapClearedIt() {
		when(operatonClientMock.getProcessDefinitionXml(any())).thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml(modelXml));

		processModelCache.getActivityName(DEFINITION_ID, "close_errand");
		for (var version = 2; version <= MAX_MODELS + 1; version++) {
			processModelCache.getActivityName("rakel-ekonomiskt-bistand-nyansokan:%d:3c3755ad-b1a7-11f1-af7f-7aca4f79b75a".formatted(version), "close_errand");
		}

		assertThat(processModelCache.getActivityName(DEFINITION_ID, "close_errand")).isEqualTo("Close errand");
		verify(operatonClientMock, times(2)).getProcessDefinitionXml(DEFINITION_ID);
	}

	@Test
	void answersNullForAModelItCannotParse() {
		when(operatonClientMock.getProcessDefinitionXml(DEFINITION_ID)).thenReturn(new ProcessDefinitionDiagramDto().bpmn20Xml("<bpmn:definitions"));

		assertThat(processModelCache.getActivityName(DEFINITION_ID, "handlaggare_decision")).isNull();
	}
}
