package com.tomato.live.tracking.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.TrackingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Live Tracking", description = "Real-time SSE tracking stream, snapshots, and honest ETA")
public class TrackingController {

    private final TrackingService trackingService;

    public TrackingController(TrackingService trackingService) {
        this.trackingService = trackingService;
    }

    @GetMapping(value = "/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Open real-time SSE tracking stream for an order")
    public SseEmitter trackOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestParam(value = "ticket", required = false) String ticket) {
        return trackingService.openStream(principal, id, ticket);
    }

    @GetMapping("/{id}/tracking-snapshot")
    @Operation(summary = "Fetch current tracking snapshot including honest ETA and rider GPS")
    public ResponseEntity<TrackingDtos.TrackingSnapshot> getSnapshot(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(trackingService.getSnapshot(principal, id));
    }

    @PostMapping("/{id}/track-ticket")
    @Operation(summary = "Issue a short-lived single-use SSE ticket for browser EventSource")
    public ResponseEntity<TrackingDtos.SseTicketResponse> issueTicket(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(trackingService.issueSseTicket(principal, id));
    }
}
