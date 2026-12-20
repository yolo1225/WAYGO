package com.waygo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class WaygoApplication {

  public static void main(String[] args) {
    SpringApplication.run(WaygoApplication.class, args);
  }
}
