package com.example.commerce.service;

import com.example.commerce.dto.CategoryRequestDTO;
import com.example.commerce.dto.CategoryResponseDTO;
import com.example.commerce.entity.Category;
import com.example.commerce.repository.CategoryRepository;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.exception.CategoryNameConflictException;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CategoryService {
    private final CategoryRepository categories;

    public CategoryService(CategoryRepository categories) {
        this.categories = categories;
    }

    public List<CategoryResponseDTO> listCategories() {
        return categories.findAllByOrderByNameKeyAsc().stream().map(CategoryResponseDTO::new).toList();
    }

    public CategoryResponseDTO getCategory(Long id) {
        return new CategoryResponseDTO(categories.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id)));
    }

    @Transactional
    public CategoryResponseDTO createCategory(CategoryRequestDTO request) {
        String name = request.name().trim();
        String key = name.toLowerCase(Locale.ROOT);
        if (categories.existsByNameKey(key)) {
            throw new CategoryNameConflictException();
        }
        Category category = new Category();
        category.setName(name);
        category.setNameKey(key);
        try {
            return new CategoryResponseDTO(categories.saveAndFlush(category));
        } catch (DataIntegrityViolationException ex) {
            throw new CategoryNameConflictException(ex);
        }
    }
}
