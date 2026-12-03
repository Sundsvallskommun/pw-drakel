package se.sundsvall.drakel;

import org.springframework.cloud.openfeign.EnableFeignClients;
import se.sundsvall.dept44.ServiceApplication;

import static org.springframework.boot.SpringApplication.run;

@ServiceApplication
@EnableFeignClients
public class Application {
	static void main(String... args) {
		run(Application.class, args);
	}
}
