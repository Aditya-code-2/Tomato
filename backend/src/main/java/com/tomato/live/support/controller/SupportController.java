package com.tomato.live.support.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.support.dto.SupportDtos;
import com.tomato.live.support.service.SupportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
@Tag(name = "AI Customer Support", description = "Tool-grounded AI support assistant and delay classification")
public class SupportController {

    private final SupportService supportService;

    public SupportController(SupportService supportService) {
        this.supportService = supportService;
    }

    @PostMapping("/ask")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
    @Operation(summary = "Ask AI support using verified read-only database and Redis tools")
    public ResponseEntity<SupportDtos.AskSupportResponse> ask(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SupportDtos.AskSupportRequest request) {
        return ResponseEntity.ok(supportService.ask(principal, request));
    }
}
