package com.localllm.locie;

import com.localllm.locie.auth.PasswordResetCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LocieApplication {

	public static void main(String[] args) {
		if (PasswordResetCli.requested(args)) {
			System.exit(PasswordResetCli.run(args));
		}
		SpringApplication.run(LocieApplication.class, args);
	}

}
