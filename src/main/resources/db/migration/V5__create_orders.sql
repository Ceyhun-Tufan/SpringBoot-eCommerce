CREATE TABLE orders
(
    id                  UUID                     NOT NULL,
    user_id             UUID                     NOT NULL,
    status              VARCHAR(32)              NOT NULL,
    subtotal_minor      BIGINT                   NOT NULL,
    total_minor         BIGINT                   NOT NULL,
    currency            VARCHAR(3)               NOT NULL,
    shipping_address    JSONB                    NOT NULL,
    cancellation_reason TEXT,
    version             BIGINT                   NOT NULL DEFAULT 0,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT orders_status_check CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'FULFILLED', 'CANCELLED', 'REFUNDED')),
    CONSTRAINT orders_subtotal_non_negative_check CHECK (subtotal_minor >= 0),
    CONSTRAINT orders_total_non_negative_check CHECK (total_minor >= 0),
    CONSTRAINT orders_currency_length_check CHECK (char_length(currency) = 3)
);

CREATE INDEX orders_user_created_id_idx
    ON orders (user_id, created_at DESC, id DESC);

CREATE INDEX orders_status_idx
    ON orders (status);

CREATE TABLE order_items
(
    id                    UUID   NOT NULL,
    order_id              UUID   NOT NULL,
    sku_id                UUID   NOT NULL,
    product_id            UUID   NOT NULL,
    product_name_snapshot TEXT   NOT NULL,
    sku_code_snapshot     TEXT   NOT NULL,
    unit_price_minor      BIGINT NOT NULL,
    quantity              INT    NOT NULL,
    line_total_minor      BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT order_items_order_fk FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT order_items_unit_price_non_negative_check CHECK (unit_price_minor >= 0),
    CONSTRAINT order_items_quantity_positive_check CHECK (quantity > 0),
    CONSTRAINT order_items_line_total_non_negative_check CHECK (line_total_minor >= 0)
);

CREATE INDEX order_items_order_id_idx
    ON order_items (order_id);
