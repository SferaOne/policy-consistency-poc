package com.example.policy.projector;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ProjectorApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProjectorApplication.class, args);
    }
}
