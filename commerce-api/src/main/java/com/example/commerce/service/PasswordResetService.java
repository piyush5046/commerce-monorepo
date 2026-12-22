package com.example.commerce.service;

import com.example.commerce.dto.PasswordResetCompletionDTO;
import com.example.commerce.entity.PasswordResetToken;
import com.example.commerce.repository.PasswordResetTokenRepository;
import com.example.commerce.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordResetService {

    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    private static final Duration REQUEST_COOLDOWN = Duration.ofMinutes(1);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final NotificationOutboxService outboxService;
    private final PasswordEncoder passwordEncoder;
    private final String frontendBaseUrl;

    public PasswordResetService(
        UserRepository userRepository,
        PasswordResetTokenRepository tokenRepository,
        NotificationOutboxService outboxService,
        PasswordEncoder passwordEncoder,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.outboxService = outboxService;
        this.passwordEncoder = passwordEncoder;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void requestReset(String email) {
        userRepository.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            Instant now = Instant.now();
            if (tokenRepository.existsByUser_IdAndCreatedAtAfter(user.getId(), now.minus(REQUEST_COOLDOWN))) return;
            tokenRepository.invalidateActiveForUser(user.getId(), now);

            byte[] random = new byte[32];
            SECURE_RANDOM.nextBytes(random);
            String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(random);

            PasswordResetToken resetToken = new PasswordResetToken();
            resetToken.setUser(user);
            resetToken.setTokenHash(hash(rawToken));
            resetToken.setExpiresAt(now.plus(TOKEN_LIFETIME));
            tokenRepository.saveAndFlush(resetToken);

            String link = frontendBaseUrl + "/reset-password?token=" + rawToken;
            outboxService.enqueueAccountMessage(
                "password-reset:" + UUID.randomUUID(),
                user.getEmail(),
                "Reset your Commerce Store password",
                "Use this link within 30 minutes to reset your password:\n" + link
                    + "\n\nIf you did not request this, you can ignore this email."
            );
        });
    }

    @Transactional
    public void completeReset(PasswordResetCompletionDTO request) {
        Instant now = Instant.now();
        PasswordResetToken resetToken = tokenRepository
            .findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(hash(request.token()), now)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "This password reset link is invalid or expired."
            ));
        var user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.incrementTokenVersion();
        tokenRepository.invalidateActiveForUser(user.getId(), now);
        userRepository.flush();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
