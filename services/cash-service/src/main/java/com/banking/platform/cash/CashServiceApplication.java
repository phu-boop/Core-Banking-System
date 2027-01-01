package com.banking.platform.cash;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CashServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(CashServiceApplication.class, args);
    }
}
