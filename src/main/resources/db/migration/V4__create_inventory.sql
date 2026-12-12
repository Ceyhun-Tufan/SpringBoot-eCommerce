CREATE TABLE inventory_items
(
    sku_id        UUID                     NOT NULL,
    available_qty INT                      NOT NULL,
    reserved_qty  INT                      NOT NULL DEFAULT 0,
    version       BIGINT                   NOT NULL DEFAULT 0,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (sku_id),
    CONSTRAINT inventory_available_non_negative_check CHECK (available_qty >= 0),
    CONSTRAINT inventory_reserved_non_negative_check CHECK (reserved_qty >= 0)
);

CREATE TABLE stock_reservations
(
    id         UUID                     NOT NULL,
    order_id   UUID                     NOT NULL,
    sku_id     UUID                     NOT NULL,
    quantity   INT                      NOT NULL,
    status     VARCHAR(20)              NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT stock_reservations_order_sku_unique UNIQUE (order_id, sku_id),
    CONSTRAINT stock_reservations_sku_fk FOREIGN KEY (sku_id) REFERENCES inventory_items (sku_id) ON DELETE RESTRICT,
    CONSTRAINT stock_reservations_qty_positive_check CHECK (quantity > 0),
    CONSTRAINT stock_reservations_status_check CHECK (status IN ('ACTIVE', 'COMMITTED', 'RELEASED', 'EXPIRED'))
);

CREATE INDEX stock_reservations_order_id_idx ON stock_reservations (order_id);
CREATE INDEX stock_reservations_active_expires_idx ON stock_reservations (expires_at) WHERE status = 'ACTIVE';
