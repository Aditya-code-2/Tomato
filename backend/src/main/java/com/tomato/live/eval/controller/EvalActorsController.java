package com.tomato.live.eval.controller;

import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.UnauthorizedException;
import com.tomato.live.eval.dto.EvalDtos;
import com.tomato.live.eval.service.EvalActorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/eval")
@ConditionalOnProperty(prefix = "tomato.eval", name = "enabled", havingValue = "true")
@Tag(name = "Evaluation Hooks", description = "Feature-flagged automated evaluation endpoints")
public class EvalActorsController {

    private final EvalActorService evalActorService;
    private final TomatoProperties properties;

    public EvalActorsController(EvalActorService evalActorService, TomatoProperties properties) {
        this.evalActorService = evalActorService;
        this.properties = properties;
    }

    @PostMapping("/actors")
    @Operation(summary = "Seed evaluation riders (with Redis GEO coordinates), restaurants, and customers")
    public ResponseEntity<EvalDtos.EvalActorsResponse> createActors(
            @RequestHeader(value = "X-Eval-Secret", required = false) String providedSecret,
            @Valid @RequestBody EvalDtos.EvalActorsRequest request) {
        String configuredSecret = properties.eval().secret();
        if (configuredSecret != null && !configuredSecret.isBlank()) {
            byte[] expectedBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = (providedSecret == null ? "" : providedSecret).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                throw new UnauthorizedException("INVALID_EVAL_SECRET", "Invalid or missing X-Eval-Secret header");
            }
        }
        return ResponseEntity.ok(evalActorService.createActors(request));
    }
}
