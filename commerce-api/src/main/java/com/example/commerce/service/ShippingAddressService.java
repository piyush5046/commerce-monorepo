package com.example.commerce.service;

import com.example.commerce.dto.ShippingAddressRequestDTO;
import com.example.commerce.dto.ShippingAddressResponseDTO;
import com.example.commerce.entity.ShippingAddress;
import com.example.commerce.entity.User;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ShippingAddressRepository;
import com.example.commerce.repository.UserRepository;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ShippingAddressService {

    private final ShippingAddressRepository addressRepository;
    private final UserRepository userRepository;

    public ShippingAddressService(
        ShippingAddressRepository addressRepository,
        UserRepository userRepository
    ) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
    }

    public List<ShippingAddressResponseDTO> getAddresses(Authentication auth) {
        User user = resolveUser(auth);
        return addressRepository.findAllByUserIdOrderByDefaultAddressDescIdAsc(user.getId())
            .stream()
            .map(ShippingAddressResponseDTO::new)
            .toList();
    }

    @Transactional
    public ShippingAddressResponseDTO createAddress(
        Authentication auth,
        ShippingAddressRequestDTO request
    ) {
        User user = resolveUser(auth);
        ShippingAddress address = new ShippingAddress();
        address.setUser(user);
        applyRequest(address, request);
        boolean makeDefault = request.defaultAddress() || !addressRepository.existsByUserId(user.getId());
        if (makeDefault) {
            clearDefaultForUser(user.getId());
        }
        address.setDefaultAddress(makeDefault);
        return new ShippingAddressResponseDTO(addressRepository.save(address));
    }

    @Transactional
    public ShippingAddressResponseDTO updateAddress(
        Long id,
        Authentication auth,
        ShippingAddressRequestDTO request
    ) {
        User user = resolveUser(auth);
        ShippingAddress address = findOwnedAddress(id, user.getId());
        boolean wasDefault = address.isDefaultAddress();
        if (request.defaultAddress()) {
            clearDefaultForUser(user.getId());
        }
        applyRequest(address, request);
        if (request.defaultAddress()) {
            address.setDefaultAddress(true);
        } else if (wasDefault) {
            var nextDefault = addressRepository.findFirstByUserIdAndIdNotOrderByIdAsc(user.getId(), id);
            address.setDefaultAddress(nextDefault.isEmpty());
            nextDefault.ifPresent(next -> next.setDefaultAddress(true));
        } else {
            address.setDefaultAddress(false);
        }
        return new ShippingAddressResponseDTO(addressRepository.save(address));
    }

    @Transactional
    public ShippingAddressResponseDTO setDefaultAddress(Long id, Authentication auth) {
        User user = resolveUser(auth);
        ShippingAddress address = findOwnedAddress(id, user.getId());
        clearDefaultForUser(user.getId());
        address.setDefaultAddress(true);
        return new ShippingAddressResponseDTO(addressRepository.save(address));
    }

    @Transactional
    public void deleteAddress(Long id, Authentication auth) {
        User user = resolveUser(auth);
        ShippingAddress address = findOwnedAddress(id, user.getId());
        boolean wasDefault = address.isDefaultAddress();
        addressRepository.delete(address);
        if (wasDefault) {
            addressRepository.findAllByUserIdOrderByDefaultAddressDescIdAsc(user.getId())
                .stream()
                .findFirst()
                .ifPresent(nextDefault -> {
                    nextDefault.setDefaultAddress(true);
                    addressRepository.save(nextDefault);
                });
        }
    }

    private ShippingAddress findOwnedAddress(Long id, Long userId) {
        return addressRepository.findByIdAndUserId(id, userId)
            .orElseThrow(() -> new ResourceNotFoundException("Shipping address not found with id: " + id));
    }

    private void clearDefaultForUser(Long userId) {
        addressRepository.findAllByUserIdOrderByDefaultAddressDescIdAsc(userId)
            .forEach(address -> address.setDefaultAddress(false));
    }

    private void applyRequest(ShippingAddress address, ShippingAddressRequestDTO request) {
        address.setLabel(request.label().trim());
        address.setRecipientName(request.recipientName().trim());
        address.setPhone(request.phone().trim());
        address.setAddressLine1(request.addressLine1().trim());
        address.setAddressLine2(request.addressLine2() == null ? null : request.addressLine2().trim());
        address.setCity(request.city().trim());
        address.setRegion(request.region().trim());
        address.setPostalCode(request.postalCode().trim());
        address.setCountry(request.country().trim());
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}
