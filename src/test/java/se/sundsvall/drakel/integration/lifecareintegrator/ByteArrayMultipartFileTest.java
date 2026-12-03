package se.sundsvall.drakel.integration.lifecareintegrator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ByteArrayMultipartFileTest {

	private static final byte[] CONTENT = "pdf".getBytes();

	@TempDir
	private Path directory;

	@Test
	void describesTheFileItHolds() throws IOException {
		final var file = new ByteArrayMultipartFile("file", "EB-1_ansokan.pdf", "application/pdf", CONTENT);

		assertThat(file.getName()).isEqualTo("file");
		assertThat(file.getOriginalFilename()).isEqualTo("EB-1_ansokan.pdf");
		assertThat(file.getContentType()).isEqualTo("application/pdf");
		assertThat(file.isEmpty()).isFalse();
		assertThat(file.getSize()).isEqualTo(3);
		assertThat(file.getBytes()).isEqualTo(CONTENT);
		assertThat(file.getInputStream().readAllBytes()).isEqualTo(CONTENT);
	}

	@Test
	void isEmptyWithoutContent() {
		assertThat(new ByteArrayMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]).isEmpty()).isTrue();
	}

	@Test
	void writesTheContentToAPathAndAFile() throws IOException {
		final var file = new ByteArrayMultipartFile("file", "EB-1_ansokan.pdf", "application/pdf", CONTENT);
		final var path = directory.resolve("path.pdf");
		final var other = directory.resolve("file.pdf");

		file.transferTo(path);
		file.transferTo(other.toFile());

		assertThat(Files.readAllBytes(path)).isEqualTo(CONTENT);
		assertThat(Files.readAllBytes(other)).isEqualTo(CONTENT);
	}
}
