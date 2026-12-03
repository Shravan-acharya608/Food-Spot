package com.foodspot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FoodSpotApplication {

    public static void main(String[] args) {
        SpringApplication.run(FoodSpotApplication.class, args);
    }
}
