package de.ibourk.validator;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ValidatorApplication {

    /** {@code validate ...} runs the command line validator and exits; anything else starts the web service. */
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("validate")) {
            System.exit(Cli.run(Arrays.copyOfRange(args, 1, args.length), System.out, System.err));
        }
        SpringApplication.run(ValidatorApplication.class, args);
    }
}
