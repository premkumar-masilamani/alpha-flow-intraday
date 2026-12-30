-- ==========================================
-- 14. WIDE INTRADAY INDICATOR VALUES
-- ==========================================

CREATE TABLE IF NOT EXISTS public.intraday_indicator_values (
    price_time                 TIMESTAMPTZ NOT NULL,
    ticker_id                  BIGINT NOT NULL REFERENCES public.tickers(ticker_id) ON DELETE CASCADE,
    supertrend_close_7_3_val   REAL,
    supertrend_close_14_2_val  REAL,
    supertrend_close_21_1_val  REAL,
    sma_volume_20              REAL,
    supertrend_close_7_3_dir   SMALLINT,
    supertrend_close_14_2_dir  SMALLINT,
    supertrend_close_21_1_dir  SMALLINT,
    PRIMARY KEY (ticker_id, price_time)
);
