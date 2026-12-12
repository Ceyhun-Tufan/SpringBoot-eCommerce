CREATE TABLE payments
(
    id                  UUID                     NOT NULL,
    order_id            UUID                     NOT NULL,
    user_id             UUID                     NOT NULL,
    provider            VARCHAR(32)              NOT NULL,
    provider_payment_id VARCHAR(128)             NOT NULL,
    client_secret       VARCHAR(128)             NOT NULL,
    amount_minor        BIGINT                   NOT NULL,
    currency            VARCHAR(3)               NOT NULL,
    status              VARCHAR(32)              NOT NULL,
    failure_reason      TEXT,
    version             BIGINT                   NOT NULL DEFAULT 0,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT payments_order_id_unique UNIQUE (order_id),
    CONSTRAINT payments_provider_payment_id_unique UNIQUE (provider_payment_id),
    CONSTRAINT payments_amount_non_negative_check CHECK (amount_minor >= 0),
    CONSTRAINT payments_currency_length_check CHECK (char_length(currency) = 3),
    CONSTRAINT payments_status_check CHECK (status IN ('INITIATED', 'SUCCEEDED', 'FAILED', 'REFUNDED'))
);

CREATE INDEX payments_user_id_idx ON payments (user_id);

CREATE TABLE webhook_events
(
    event_id    VARCHAR(128)             NOT NULL,
    provider    VARCHAR(32)              NOT NULL,
    event_type  VARCHAR(64)              NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (event_id)
);

CREATE TABLE notification_logs
(
    id              UUID                     NOT NULL,
    event_key       VARCHAR(128)             NOT NULL,
    user_id         UUID                     NOT NULL,
    recipient_email TEXT                     NOT NULL,
    channel         VARCHAR(32)              NOT NULL,
    template        VARCHAR(64)              NOT NULL,
    subject         TEXT                     NOT NULL,
    payload         JSONB                    NOT NULL,
    status          VARCHAR(32)              NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id),
    CONSTRAINT notification_logs_event_key_unique UNIQUE (event_key),
    CONSTRAINT notification_logs_channel_check CHECK (channel IN ('EMAIL')),
    CONSTRAINT notification_logs_status_check CHECK (status IN ('SENT', 'FAILED'))
);

CREATE INDEX notification_logs_user_created_idx
    ON notification_logs (user_id, created_at DESC);
