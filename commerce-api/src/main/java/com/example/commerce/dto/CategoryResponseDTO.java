package com.example.commerce.dto;

import com.example.commerce.entity.Category;

public record CategoryResponseDTO(Long id, String name) {
    public CategoryResponseDTO(Category category) {
        this(category.getId(), category.getName());
    }
}
