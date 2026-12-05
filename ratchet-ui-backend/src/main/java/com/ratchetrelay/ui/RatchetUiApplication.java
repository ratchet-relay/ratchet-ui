package com.ratchetrelay.ui;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** The Ratchet UI: a web UI to manage Ratchet servers, used by teams as a shared service. */
@SpringBootApplication
public class RatchetUiApplication {

    /**
     * Starts the application.
     *
     * @param args command line arguments, as Spring Boot reads them
     */
    public static void main(String[] args) {
        SpringApplication.run(RatchetUiApplication.class, args);
    }
}
