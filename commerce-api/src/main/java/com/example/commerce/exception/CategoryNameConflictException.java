package com.example.commerce.exception;

public class CategoryNameConflictException extends RuntimeException {
    public CategoryNameConflictException() {
        super("Category name already exists");
    }

    public CategoryNameConflictException(Throwable cause) {
        super("Category name already exists", cause);
    }
}
