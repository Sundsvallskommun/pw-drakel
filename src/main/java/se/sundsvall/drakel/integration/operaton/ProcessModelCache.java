package se.sundsvall.drakel.integration.operaton;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import static java.nio.charset.StandardCharsets.UTF_8;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

/**
 * The display names of a model's elements, read from the deployed XML because the runtime API answers with ids alone.
 */
@Component
public class ProcessModelCache {

	private static final Logger LOG = LoggerFactory.getLogger(ProcessModelCache.class);

	private static final String BPMN_NAMESPACE = "http://www.omg.org/spec/BPMN/20100524/MODEL";
	private static final String ID_ATTRIBUTE = "id";
	private static final String NAME_ATTRIBUTE = "name";

	// A deployed definition never changes, so nothing goes stale. The cap is what keeps a long-lived pod from holding
	// every version it ever saw.
	private static final int MAX_MODELS = 100;

	private final Map<String, Map<String, String>> namesByDefinition = new ConcurrentHashMap<>();

	private final OperatonClient operatonClient;

	ProcessModelCache(final OperatonClient operatonClient) {
		this.operatonClient = operatonClient;
	}

	/** Null when the model gives the element no name, or cannot be read. */
	public String getActivityName(final String processDefinitionId, final String activityId) {
		return getNames(processDefinitionId).get(activityId);
	}

	private Map<String, String> getNames(final String processDefinitionId) {
		return Optional.ofNullable(namesByDefinition.get(processDefinitionId))
			.orElseGet(() -> loadNames(processDefinitionId));
	}

	// Not computeIfAbsent: a model that could not be read must not be cached, or the names stay empty until a restart.
	private Map<String, String> loadNames(final String processDefinitionId) {
		try {
			final var names = parseNames(operatonClient.getProcessDefinitionXml(processDefinitionId).getBpmn20Xml());
			// Cleared rather than evicted one by one: rereading the handful of definitions in use costs one call each.
			if (namesByDefinition.size() >= MAX_MODELS) {
				namesByDefinition.clear();
			}
			namesByDefinition.put(processDefinitionId, names);
			return names;
		} catch (final ParserConfigurationException | SAXException | IOException | RuntimeException e) {
			LOG.warn("Could not read the model of process definition {}, reporting without names", sanitizeForLogging(processDefinitionId), e);
			return Map.of();
		}
	}

	private static Map<String, String> parseNames(final String xml) throws ParserConfigurationException, SAXException, IOException {
		final var factory = DocumentBuilderFactory.newInstance();
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setNamespaceAware(true);

		final var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(UTF_8)));
		final var names = new HashMap<String, String>();

		final var elements = document.getElementsByTagNameNS(BPMN_NAMESPACE, "*");
		for (var i = 0; i < elements.getLength(); i++) {
			final var element = (Element) elements.item(i);
			final var id = element.getAttribute(ID_ATTRIBUTE);
			final var name = element.getAttribute(NAME_ATTRIBUTE);
			if (!id.isBlank() && !name.isBlank()) {
				names.put(id, name);
			}
		}

		return Map.copyOf(names);
	}
}
