package com.example.commerce.repository;

import com.example.commerce.entity.Category;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    boolean existsByNameKey(String nameKey);
    List<Category> findAllByOrderByNameKeyAsc();
}
