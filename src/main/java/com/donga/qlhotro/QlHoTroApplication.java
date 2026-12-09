package com.donga.qlhotro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class QlHoTroApplication {

    public static void main(String[] args) {
        SpringApplication.run(QlHoTroApplication.class, args);
    }
}
