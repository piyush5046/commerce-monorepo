package com.example.commerce.controller;

import com.example.commerce.dto.ShippingAddressRequestDTO;
import com.example.commerce.dto.ShippingAddressResponseDTO;
import com.example.commerce.service.ShippingAddressService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/addresses")
@CrossOrigin(origins = "http://localhost:4200")
public class ShippingAddressController {

    private final ShippingAddressService addressService;

    public ShippingAddressController(ShippingAddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    public List<ShippingAddressResponseDTO> listAddresses(Authentication auth) {
        return addressService.getAddresses(auth);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShippingAddressResponseDTO createAddress(
        @Valid @RequestBody ShippingAddressRequestDTO request,
        Authentication auth
    ) {
        return addressService.createAddress(auth, request);
    }

    @PutMapping("/{id}")
    public ShippingAddressResponseDTO updateAddress(
        @PathVariable Long id,
        @Valid @RequestBody ShippingAddressRequestDTO request,
        Authentication auth
    ) {
        return addressService.updateAddress(id, auth, request);
    }

    @PatchMapping("/{id}/default")
    public ShippingAddressResponseDTO setDefaultAddress(
        @PathVariable Long id,
        Authentication auth
    ) {
        return addressService.setDefaultAddress(id, auth);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAddress(@PathVariable Long id, Authentication auth) {
        addressService.deleteAddress(id, auth);
    }
}
