package com.docuseal.esignature;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EsignatureJavaDemoApplication {

  public static void main(String[] args) {
    SpringApplication.run(EsignatureJavaDemoApplication.class, args);
  }

  /** Dates and times of the app are UTC, as the API contract requires. */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
