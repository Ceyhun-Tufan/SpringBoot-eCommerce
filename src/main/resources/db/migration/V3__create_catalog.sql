CREATE TABLE categories
(
    id         UUID                     NOT NULL,
    parent_id  UUID,
    slug       VARCHAR(120)             NOT NULL,
    name       VARCHAR(120)             NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT categories_slug_unique UNIQUE (slug),
    CONSTRAINT categories_parent_fk FOREIGN KEY (parent_id) REFERENCES categories (id) ON DELETE RESTRICT
);

CREATE INDEX categories_parent_id_idx ON categories (parent_id);

CREATE TABLE products
(
    id            UUID                     NOT NULL,
    category_id   UUID                     NOT NULL,
    slug          VARCHAR(160)             NOT NULL,
    name          VARCHAR(200)             NOT NULL,
    description   TEXT                     NOT NULL,
    status        VARCHAR(20)              NOT NULL,
    search_vector TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('english', coalesce(name, '')), 'A') ||
        setweight(to_tsvector('english', coalesce(description, '')), 'B')
    ) STORED,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT products_slug_unique UNIQUE (slug),
    CONSTRAINT products_category_fk FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT products_status_check CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED'))
);

CREATE INDEX products_search_vector_gin_idx ON products USING GIN (search_vector);
CREATE INDEX products_status_created_id_idx ON products (status, created_at DESC, id DESC);
CREATE INDEX products_category_id_idx ON products (category_id);

CREATE TABLE skus
(
    id          UUID                     NOT NULL,
    product_id  UUID                     NOT NULL,
    sku_code    VARCHAR(64)              NOT NULL,
    attributes  JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    price_minor BIGINT                   NOT NULL,
    currency    VARCHAR(3)               NOT NULL,
    active      BOOLEAN                  NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT skus_sku_code_unique UNIQUE (sku_code),
    CONSTRAINT skus_product_fk FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE,
    CONSTRAINT skus_price_non_negative_check CHECK (price_minor >= 0),
    CONSTRAINT skus_currency_len_check CHECK (char_length(currency) = 3)
);

CREATE INDEX skus_product_id_idx ON skus (product_id);
CREATE INDEX skus_active_price_idx ON skus (product_id, price_minor) WHERE active = TRUE;
