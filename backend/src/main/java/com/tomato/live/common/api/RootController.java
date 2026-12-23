package com.tomato.live.common.api;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Hidden
public class RootController {

    @GetMapping("/")
    public Map<String, Object> root() {
        return Map.of(
                "service", "tomato-live",
                "status", "UP",
                "docs", "/docs",
                "openapi", "/v3/api-docs",
                "health", "/actuator/health"
        );
    }
}
