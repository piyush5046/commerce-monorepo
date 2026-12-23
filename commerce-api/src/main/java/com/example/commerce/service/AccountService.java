package com.example.commerce.service;

import com.example.commerce.dto.AccountProfileResponseDTO;
import com.example.commerce.dto.AbandonedCartPreferencesResponseDTO;
import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ChangePasswordRequestDTO;
import com.example.commerce.dto.ShipmentNotificationPreferencesRequestDTO;
import com.example.commerce.dto.ShipmentNotificationPreferencesResponseDTO;
import com.example.commerce.dto.UpdateAccountProfileRequestDTO;
import com.example.commerce.entity.User;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AbandonedCartReminderService abandonedCartReminders;

    public AccountService(
        UserRepository userRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        AbandonedCartReminderService abandonedCartReminders
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.abandonedCartReminders = abandonedCartReminders;
    }

    @Transactional(readOnly = true)
    public AccountProfileResponseDTO getProfile(String email) {
        return toProfile(findUser(email));
    }

    @Transactional
    public AccountProfileResponseDTO updateProfile(String email, UpdateAccountProfileRequestDTO request) {
        User user = findUser(email);
        user.setDisplayName(request.displayName().trim());
        return toProfile(user);
    }

    @Transactional(readOnly = true)
    public ShipmentNotificationPreferencesResponseDTO getShipmentNotificationPreferences(String email) {
        return toShipmentNotificationPreferences(findUser(email));
    }

    @Transactional
    public ShipmentNotificationPreferencesResponseDTO updateShipmentNotificationPreferences(
        String email,
        ShipmentNotificationPreferencesRequestDTO request
    ) {
        User user = findUser(email);
        user.setOutForDeliveryEmailEnabled(request.outForDeliveryEmails());
        user.setDeliveryExceptionEmailEnabled(request.deliveryExceptionEmails());
        if (request.deliveryExceptionResolutionEmails() != null) {
            user.setDeliveryExceptionResolutionEmailEnabled(request.deliveryExceptionResolutionEmails());
        }
        if (request.estimatedDeliveryEmails() != null) {
            user.setEstimatedDeliveryEmailEnabled(request.estimatedDeliveryEmails());
        }
        return toShipmentNotificationPreferences(user);
    }

    public AbandonedCartPreferencesResponseDTO getAbandonedCartPreferences(String email) {
        return abandonedCartReminders.getPreferences(email);
    }

    public AbandonedCartPreferencesResponseDTO updateAbandonedCartPreferences(String email, boolean enabled) {
        return abandonedCartReminders.updatePreferences(email, enabled);
    }

    @Transactional
    public AuthResponseDTO changePassword(String email, ChangePasswordRequestDTO request) {
        User user = findUser(email);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.incrementTokenVersion();
        userRepository.flush();
        return new AuthResponseDTO(jwtService.generateToken(user), user.getEmail(), user.getRole());
    }

    private User findUser(String email) {
        return userRepository.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found"));
    }

    private AccountProfileResponseDTO toProfile(User user) {
        return new AccountProfileResponseDTO(user.getEmail(), user.getDisplayName(), user.getRole(),
            user.getCreatedAt(), user.isEmailVerified());
    }

    private ShipmentNotificationPreferencesResponseDTO toShipmentNotificationPreferences(User user) {
        return new ShipmentNotificationPreferencesResponseDTO(
            user.isOutForDeliveryEmailEnabled(),
            user.isDeliveryExceptionEmailEnabled(),
            user.isDeliveryExceptionResolutionEmailEnabled(),
            user.isEstimatedDeliveryEmailEnabled()
        );
    }
}
