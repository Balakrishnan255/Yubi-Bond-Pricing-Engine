-- H2 (MODE=PostgreSQL) test schema mirroring V1__initial_schema.sql for fast repository tests.
-- DIFFERENCE FROM POSTGRESQL V1 MIGRATION:
-- H2 does not support PostgreSQL partial unique index predicates ("WHERE batch_id IS NOT NULL");
-- those two partial unique indexes are tested only against live PostgreSQL.

DROP TABLE IF EXISTS valuation_records;
DROP TABLE IF EXISTS batch_runs;
DROP TABLE IF EXISTS yield_curve_points;
DROP TABLE IF EXISTS yield_curves;
DROP TABLE IF EXISTS market_observations;
DROP TABLE IF EXISTS market_data_snapshots;
DROP TABLE IF EXISTS bonds;

CREATE TABLE bonds (
    bond_id                VARCHAR(64)              PRIMARY KEY,
    name                   VARCHAR(255)             NOT NULL,
    issuer                 VARCHAR(255)             NOT NULL,
    currency               CHAR(3)                  NOT NULL,
    face_value             NUMERIC(38, 12)          NOT NULL CHECK (face_value > 0),
    issue_date             DATE                     NOT NULL,
    maturity_date          DATE                     NOT NULL,
    coupon_rate            NUMERIC(20, 12)          NOT NULL CHECK (coupon_rate >= 0),
    coupon_frequency       VARCHAR(20)              NOT NULL CHECK (coupon_frequency IN ('ANNUAL', 'SEMIANNUAL', 'QUARTERLY', 'MONTHLY')),
    payment_rule           VARCHAR(20)              NOT NULL CHECK (payment_rule IN ('REGULAR', 'END_OF_MONTH')),
    day_count_convention   VARCHAR(30)              NOT NULL CHECK (day_count_convention IN ('ACT_360', 'ACT_365_FIXED', 'ACT_ACT_ISDA', 'THIRTY_360_US')),
    compounding_convention VARCHAR(20)              NOT NULL CHECK (compounding_convention IN ('ANNUAL', 'SEMIANNUAL', 'QUARTERLY', 'MONTHLY', 'CONTINUOUS')),
    payment_frequency      VARCHAR(20)              NOT NULL CHECK (payment_frequency IN ('ANNUAL', 'SEMIANNUAL', 'QUARTERLY', 'MONTHLY')),
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_bonds_maturity_after_issue CHECK (maturity_date > issue_date)
);

CREATE TABLE market_data_snapshots (
    snapshot_id       VARCHAR(128)             PRIMARY KEY,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    source_file       VARCHAR(512)             NOT NULL,
    observation_count INTEGER                  NOT NULL CHECK (observation_count > 0),
    content_hash      VARCHAR(64)              NOT NULL,
    CONSTRAINT uq_market_data_snapshots_content_hash UNIQUE (content_hash)
);

CREATE TABLE market_observations (
    id                   BIGSERIAL       PRIMARY KEY,
    snapshot_id          VARCHAR(128)    NOT NULL REFERENCES market_data_snapshots (snapshot_id) ON DELETE CASCADE,
    observation_id       VARCHAR(128)    NOT NULL,
    observation_date     DATE            NOT NULL,
    yield                NUMERIC(24, 16) NOT NULL,
    currency             CHAR(3)         NOT NULL,
    instrument_reference VARCHAR(128),
    maturity_date        DATE,
    tenor                VARCHAR(32),
    CONSTRAINT uq_market_obs_snapshot_obs_id UNIQUE (snapshot_id, observation_id),
    CONSTRAINT chk_market_obs_maturity_after_obs CHECK (maturity_date IS NULL OR maturity_date > observation_date)
);

CREATE TABLE yield_curves (
    curve_id               VARCHAR(128)             PRIMARY KEY,
    snapshot_id            VARCHAR(128)             REFERENCES market_data_snapshots (snapshot_id) ON DELETE SET NULL,
    curve_date             DATE                     NOT NULL,
    currency               CHAR(3)                  NOT NULL,
    compounding_convention VARCHAR(20)              NOT NULL CHECK (compounding_convention IN ('ANNUAL', 'SEMIANNUAL', 'QUARTERLY', 'MONTHLY', 'CONTINUOUS')),
    interpolation_method   VARCHAR(20)              NOT NULL CHECK (interpolation_method IN ('NONE', 'LINEAR', 'LOG_LINEAR', 'CUBIC_SPLINE')),
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE yield_curve_points (
    id            BIGSERIAL       PRIMARY KEY,
    curve_id      VARCHAR(128)    NOT NULL REFERENCES yield_curves (curve_id) ON DELETE CASCADE,
    maturity_date DATE            NOT NULL,
    yield         NUMERIC(24, 16) NOT NULL,
    CONSTRAINT uq_yield_curve_points_curve_maturity UNIQUE (curve_id, maturity_date)
);

CREATE TABLE batch_runs (
    batch_id                  UUID                     PRIMARY KEY,
    execution_mode            VARCHAR(20)              NOT NULL CHECK (execution_mode IN ('SEQUENTIAL', 'PARALLEL')),
    configured_concurrency    INTEGER                  NOT NULL CHECK (configured_concurrency > 0),
    configured_queue_capacity INTEGER                  NOT NULL CHECK (configured_queue_capacity >= 0),
    max_batch_size            INTEGER                  NOT NULL CHECK (max_batch_size > 0),
    total_count               INTEGER                  NOT NULL CHECK (total_count > 0),
    success_count             INTEGER                  NOT NULL CHECK (success_count >= 0),
    failure_count             INTEGER                  NOT NULL CHECK (failure_count >= 0),
    started_at                TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    processing_duration_nanos BIGINT                   NOT NULL CHECK (processing_duration_nanos >= 0),
    CONSTRAINT chk_batch_runs_counts CHECK (success_count + failure_count = total_count),
    CONSTRAINT chk_batch_runs_timestamps CHECK (completed_at >= started_at)
);

CREATE TABLE valuation_records (
    id                            UUID                     PRIMARY KEY,
    catalog_bond_id               VARCHAR(64)              REFERENCES bonds (bond_id) ON DELETE SET NULL,
    bond_id                       VARCHAR(64)              NOT NULL,
    batch_id                      UUID                     REFERENCES batch_runs (batch_id) ON DELETE CASCADE,
    item_index                    INTEGER                  CHECK (item_index IS NULL OR item_index >= 0),
    correlation_id                VARCHAR(128),
    valuation_date                DATE                     NOT NULL,
    market_yield                  NUMERIC(24, 16),
    market_data_reference         VARCHAR(128),
    discount_day_count_convention VARCHAR(30)              NOT NULL CHECK (discount_day_count_convention IN ('ACT_360', 'ACT_365_FIXED', 'ACT_ACT_ISDA', 'THIRTY_360_US')),
    compounding_convention        VARCHAR(20)              NOT NULL CHECK (compounding_convention IN ('ANNUAL', 'SEMIANNUAL', 'QUARTERLY', 'MONTHLY', 'CONTINUOUS')),
    status                        VARCHAR(20)              NOT NULL CHECK (status IN ('SUCCESS', 'FAILURE')),
    failure_type                  VARCHAR(30)              NOT NULL CHECK (failure_type IN ('NONE', 'VALIDATION_ERROR', 'PROCESSING_ERROR', 'TASK_REJECTED', 'INTERRUPTED')),
    currency                      CHAR(3),
    clean_price                   NUMERIC(38, 12),
    dirty_price                   NUMERIC(38, 12),
    accrued_interest              NUMERIC(38, 12),
    future_cash_flow_count        INTEGER                  CHECK (future_cash_flow_count IS NULL OR future_cash_flow_count >= 0),
    error_message                 VARCHAR(1024),
    created_at                    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_valuation_status_fields CHECK (
        (status = 'SUCCESS'
            AND failure_type = 'NONE'
            AND clean_price IS NOT NULL AND clean_price >= 0
            AND dirty_price IS NOT NULL AND dirty_price >= clean_price
            AND accrued_interest IS NOT NULL AND accrued_interest >= 0
            AND currency IS NOT NULL
            AND future_cash_flow_count IS NOT NULL
            AND error_message IS NULL)
        OR
        (status = 'FAILURE'
            AND failure_type <> 'NONE'
            AND clean_price IS NULL
            AND dirty_price IS NULL
            AND accrued_interest IS NULL
            AND error_message IS NOT NULL)
    ),
    CONSTRAINT chk_valuation_batch_pair CHECK (
        (batch_id IS NULL AND item_index IS NULL)
        OR
        (batch_id IS NOT NULL AND item_index IS NOT NULL AND correlation_id IS NOT NULL)
    )
);
