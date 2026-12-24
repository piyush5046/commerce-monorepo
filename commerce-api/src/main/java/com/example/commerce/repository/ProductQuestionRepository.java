package com.example.commerce.repository;

import com.example.commerce.entity.ProductQuestion;
import com.example.commerce.entity.ProductQuestionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface ProductQuestionRepository extends JpaRepository<ProductQuestion, Long> {

    @EntityGraph(attributePaths = "product")
    Page<ProductQuestion> findByProductIdAndStatusOrderByCreatedAtDescIdDesc(
        Long productId,
        ProductQuestionStatus status,
        Pageable pageable
    );

    @EntityGraph(attributePaths = "product")
    Page<ProductQuestion> findByStatusOrderByCreatedAtAscIdAsc(
        ProductQuestionStatus status,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "product")
    @Query("select question from ProductQuestion question where question.id = :id")
    Optional<ProductQuestion> findByIdForUpdate(@Param("id") Long id);
}
