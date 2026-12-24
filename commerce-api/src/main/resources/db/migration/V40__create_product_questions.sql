CREATE TABLE product_questions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    question_text VARCHAR(1000) NOT NULL,
    answer_text VARCHAR(2000) NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    answered_by BIGINT NULL,
    answered_at TIMESTAMP NULL,
    moderated_by BIGINT NULL,
    moderated_at TIMESTAMP NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_product_questions_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_product_questions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_product_questions_answered_by FOREIGN KEY (answered_by) REFERENCES users (id),
    CONSTRAINT fk_product_questions_moderated_by FOREIGN KEY (moderated_by) REFERENCES users (id)
);

CREATE INDEX idx_product_questions_public
    ON product_questions (product_id, status, created_at, id);

CREATE INDEX idx_product_questions_moderation
    ON product_questions (status, created_at, id);
