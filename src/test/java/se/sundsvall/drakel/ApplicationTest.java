package se.sundsvall.drakel;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class ApplicationTest {

	@Autowired
	private ApplicationContext context;

	@Value("${spring.application.name}")
	private String applicationName;

	@Test
	void contextStartsWithServiceName() {
		assertThat(applicationName).isEqualTo("pw-drakel");
	}

	@Test
	void mainClassLivesInDrakelPackage() {
		assertThat(Application.class.getPackageName()).isEqualTo("se.sundsvall.drakel");
		assertThat(context.getBeanNamesForType(Application.class)).hasSize(1);
	}

	@Test
	void contextHasNoOwnRestController() {
		final var ownControllers = Arrays.stream(context.getBeanNamesForAnnotation(Controller.class))
			.map(context::getType)
			.filter(type -> type.getPackageName().startsWith("se.sundsvall"))
			.filter(type -> !type.getPackageName().startsWith("se.sundsvall.dept44"))
			.toList();

		assertThat(ownControllers).isEmpty();
	}

	@Test
	void contextHasNoBeanThatDeploysToTheEngine() {
		final var deployingBeans = Arrays.stream(context.getBeanDefinitionNames())
			.map(context::getType)
			.filter(type -> type != null && type.getName().toLowerCase().contains("deploy"))
			.toList();

		assertThat(deployingBeans).isEmpty();
	}
}
