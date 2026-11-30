package se.sundsvall.drakel;

import se.sundsvall.dept44.ServiceApplication;

import static org.springframework.boot.SpringApplication.run;

@ServiceApplication
public class Application {
	static void main(String... args) {
		run(Application.class, args);
	}
}
