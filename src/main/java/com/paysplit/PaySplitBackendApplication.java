package com.paysplit;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PaySplitBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaySplitBackendApplication.class, args);
    }
}
