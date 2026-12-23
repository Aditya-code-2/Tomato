package com.tomato.live.dispatch.service;

import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

/**
 * Safety-net sweeper catching any expired PENDING offers in case a delayed
 * RabbitMQ expiration message was dropped during broker restart.
 */
@Component
public class OfferExpirySweeper {

    private static final Logger log = LoggerFactory.getLogger(OfferExpirySweeper.class);

    private final RiderOfferRepository offerRepository;
    private final OfferService offerService;
    private final Clock clock;

    public OfferExpirySweeper(RiderOfferRepository offerRepository,
                              OfferService offerService,
                              Clock clock) {
        this.offerRepository = offerRepository;
        this.offerService = offerService;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${tomato.dispatch.expiry-sweep-ms:5000}")
    public void sweepExpiredOffers() {
        List<String> expiredIds = offerRepository.findExpiredPendingOfferIds(OfferStatus.PENDING, clock.instant());
        int expiredCount = 0;
        for (String offerId : expiredIds) {
            try {
                if (offerService.expireOffer(offerId)) {
                    expiredCount++;
                }
            } catch (RuntimeException ex) {
                log.warn("Error expiring offer {}: {}", offerId, ex.getMessage());
            }
        }
        if (expiredCount > 0) {
            log.info("Offer expiry sweep expired {} offer(s)", expiredCount);
        }
    }
}
