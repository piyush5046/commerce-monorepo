package com.example.commerce.service;

import com.example.commerce.repository.WishlistGiftReservationRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class GiftReservationExpirationScheduler {

    private static final Logger logger = LoggerFactory.getLogger(GiftReservationExpirationScheduler.class);

    private final WishlistGiftReservationRepository reservationRepository;

    public GiftReservationExpirationScheduler(WishlistGiftReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    @Scheduled(fixedDelayString = "${app.gift-registry.reservation-expiration-scan-interval-ms:60000}")
    @Transactional
    public void expireReservations() {
        int expiredCount = reservationRepository.expireUnorderedReservations(Instant.now());
        if (expiredCount > 0) {
            logger.info("Expired {} abandoned gift registry reservation(s)", expiredCount);
        }
    }
}
