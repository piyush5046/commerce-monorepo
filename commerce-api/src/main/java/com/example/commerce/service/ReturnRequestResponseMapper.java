package com.example.commerce.service;

import com.example.commerce.dto.ReturnExchangeResponseDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderReturn;

public final class ReturnRequestResponseMapper {
    private ReturnRequestResponseMapper() {}

    public static ReturnRequestResponseDTO toResponse(
        OrderReturn orderReturn,
        CarrierTrackingLinkService trackingLinks
    ) {
        return new ReturnRequestResponseDTO(
            orderReturn.getId(),
            orderReturn.getOrder().getId(),
            orderReturn.getStatus(),
            orderReturn.getReason(),
            orderReturn.getRefundAmount(),
            orderReturn.getItems().stream()
                .map(item -> new ReturnItemResponseDTO(
                    item.getOrderItem().getId(),
                    item.getOrderItem().getProductNameSnapshot(),
                    item.getOrderItem().getSkuSnapshot(),
                    item.getQuantity()
                ))
                .toList(),
            orderReturn.getAdminNote(),
            orderReturn.getReturnCarrier(),
            orderReturn.getReturnTrackingNumber(),
            trackingLinks.url(orderReturn.getReturnCarrier(), orderReturn.getReturnTrackingNumber()),
            orderReturn.getRequestedAt(),
            orderReturn.getReviewedAt(),
            orderReturn.getReceivedAt(),
            orderReturn.getCompletedAt(),
            toExchangeResponse(orderReturn, trackingLinks)
        );
    }

    private static ReturnExchangeResponseDTO toExchangeResponse(
        OrderReturn orderReturn,
        CarrierTrackingLinkService trackingLinks
    ) {
        var product = orderReturn.getExchangeProduct();
        if (product == null) return null;

        OrderItem original = orderReturn.getItems().getFirst().getOrderItem();
        Long familyId = original.getProduct().getParentProduct() == null
            ? original.getProduct().getId()
            : original.getProduct().getParentProduct().getId();
        return new ReturnExchangeResponseDTO(
            product.getId(),
            product.getName(),
            product.getSku(),
            product.getVariantSize(),
            product.getVariantColor(),
            familyId,
            original.getProduct().getId(),
            original.getUnitPriceSnapshot(),
            orderReturn.getItems().getFirst().getQuantity(),
            orderReturn.getExchangeCarrier(),
            orderReturn.getExchangeTrackingNumber(),
            trackingLinks.url(orderReturn.getExchangeCarrier(), orderReturn.getExchangeTrackingNumber()),
            orderReturn.getExchangedAt()
        );
    }
}
