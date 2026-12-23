package com.tomato.live.dispatch.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.dispatch.dto.DispatchDtos;
import com.tomato.live.dispatch.service.OfferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/riders")
@Tag(name = "Rider Dispatch Offers", description = "View, accept, and reject delivery offers")
public class RiderOfferController {

    private final OfferService offerService;

    public RiderOfferController(OfferService offerService) {
        this.offerService = offerService;
    }

    @GetMapping("/{id}/offers")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "List active non-expired PENDING delivery offers for a rider")
    public ResponseEntity<DispatchDtos.RiderOffersResponse> getOffers(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(offerService.getActiveOffersForRider(principal, id));
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "Atomically accept a delivery offer, reserve capacity, and assign the order")
    public ResponseEntity<DispatchDtos.AcceptOfferResponse> acceptOffer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String offerId) {
        return ResponseEntity.ok(offerService.acceptOffer(principal, id, offerId));
    }

    @PostMapping("/{id}/offers/{offerId}/reject")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "Reject a delivery offer and release reserved rider capacity")
    public ResponseEntity<DispatchDtos.RejectOfferResponse> rejectOffer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String offerId) {
        return ResponseEntity.ok(offerService.rejectOffer(principal, id, offerId));
    }
}
