-- Drop foreign keys referencing tickers(ticker_id) before restoring column types
ALTER TABLE IF EXISTS public.prices DROP CONSTRAINT IF EXISTS prices_ticker_id_fkey;
ALTER TABLE IF EXISTS public.prices DROP CONSTRAINT IF EXISTS intraday_prices_ticker_id_fkey;
ALTER TABLE IF EXISTS public.indicator_values DROP CONSTRAINT IF EXISTS indicator_values_ticker_id_fkey;
ALTER TABLE IF EXISTS public.live_quotes DROP CONSTRAINT IF EXISTS live_quotes_ticker_id_fkey;
ALTER TABLE IF EXISTS public.strategy_runs DROP CONSTRAINT IF EXISTS strategy_runs_ticker_id_fkey;
ALTER TABLE IF EXISTS public.angel_one_scrips DROP CONSTRAINT IF EXISTS angel_one_scrips_ticker_id_fkey;

-- Restore tickers primary key and original VARCHAR lengths
ALTER TABLE IF EXISTS public.tickers
    ALTER COLUMN ticker_id TYPE BIGINT,
    ALTER COLUMN ticker_symbol TYPE VARCHAR(50),
    ALTER COLUMN ticker_name TYPE VARCHAR(255),
    ALTER COLUMN token TYPE VARCHAR(50),
    ALTER COLUMN scrip_symbol TYPE VARCHAR(50),
    ALTER COLUMN ticker_type TYPE VARCHAR(20);
ALTER SEQUENCE IF EXISTS public.tickers_ticker_id_seq AS BIGINT;

-- Restore small-table primary keys to BIGINT
ALTER TABLE IF EXISTS public.market_holidays
    ALTER COLUMN market_holiday_id TYPE BIGINT;
ALTER SEQUENCE IF EXISTS public.market_holidays_market_holiday_id_seq AS BIGINT;

ALTER TABLE IF EXISTS public.special_trading_sessions
    ALTER COLUMN special_trading_session_id TYPE BIGINT;
ALTER SEQUENCE IF EXISTS public.special_trading_sessions_special_trading_session_id_seq AS BIGINT;

ALTER TABLE IF EXISTS public.indicator_definitions
    ALTER COLUMN indicator_definition_id TYPE BIGINT;
ALTER SEQUENCE IF EXISTS public.indicator_definitions_indicator_definition_id_seq AS BIGINT;

-- Restore prices: PK and ticker_id to BIGINT, OHLC and volume to NUMERIC(18, 4)
ALTER TABLE IF EXISTS public.prices
    ALTER COLUMN price_id TYPE BIGINT,
    ALTER COLUMN ticker_id TYPE BIGINT,
    ALTER COLUMN price_open TYPE NUMERIC(18, 4) USING (price_open / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN price_high TYPE NUMERIC(18, 4) USING (price_high / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN price_low TYPE NUMERIC(18, 4) USING (price_low / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN price_close TYPE NUMERIC(18, 4) USING (price_close / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN volume TYPE NUMERIC(18, 4) USING volume::NUMERIC(18, 4);
ALTER SEQUENCE IF EXISTS public.prices_price_id_seq AS BIGINT;

-- Restore indicator_values: ticker_id to BIGINT
ALTER TABLE IF EXISTS public.indicator_values
    ALTER COLUMN ticker_id TYPE BIGINT;

-- Restore live_quotes: PK and ticker_id to BIGINT, OHLC and change_percent to NUMERIC(18, 4)
ALTER TABLE IF EXISTS public.live_quotes
    ALTER COLUMN live_quote_id TYPE BIGINT,
    ALTER COLUMN ticker_id TYPE BIGINT,
    ALTER COLUMN ltp TYPE NUMERIC(18, 4) USING (ltp / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN high TYPE NUMERIC(18, 4) USING (high / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN low TYPE NUMERIC(18, 4) USING (low / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN close TYPE NUMERIC(18, 4) USING (close / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN open TYPE NUMERIC(18, 4) USING (open / 100.0)::NUMERIC(18, 4),
    ALTER COLUMN change_percent TYPE NUMERIC(18, 4);
ALTER SEQUENCE IF EXISTS public.live_quotes_live_quote_id_seq AS BIGINT;

-- Restore strategy_runs: PK and ticker_id to BIGINT, strategy_name to VARCHAR(100), prices/amounts to NUMERIC(18, 4)
ALTER TABLE IF EXISTS public.strategy_runs
    ALTER COLUMN strategy_run_id TYPE BIGINT,
    ALTER COLUMN ticker_id TYPE BIGINT,
    ALTER COLUMN strategy_name TYPE VARCHAR(100),
    ALTER COLUMN entry_price TYPE NUMERIC(18, 4),
    ALTER COLUMN exit_price TYPE NUMERIC(18, 4),
    ALTER COLUMN invested_amount TYPE NUMERIC(18, 4),
    ALTER COLUMN final_amount TYPE NUMERIC(18, 4);
ALTER SEQUENCE IF EXISTS public.strategy_runs_strategy_run_id_seq AS BIGINT;

-- Restore angel_one_scrips: PK and ticker_id to BIGINT, lot_size to INT, original NUMERIC and VARCHAR bounds
ALTER TABLE IF EXISTS public.angel_one_scrips
    ALTER COLUMN scrip_id TYPE BIGINT,
    ALTER COLUMN ticker_id TYPE BIGINT,
    ALTER COLUMN lot_size TYPE INT,
    ALTER COLUMN strike_price TYPE NUMERIC(18, 4),
    ALTER COLUMN tick_size TYPE NUMERIC(10, 4),
    ALTER COLUMN token TYPE VARCHAR(50),
    ALTER COLUMN symbol TYPE VARCHAR(100),
    ALTER COLUMN name TYPE VARCHAR(50),
    ALTER COLUMN instrument_type TYPE VARCHAR(20),
    ALTER COLUMN exchange TYPE VARCHAR(20);
ALTER SEQUENCE IF EXISTS public.angel_one_scrips_scrip_id_seq AS BIGINT;

-- Re-add foreign keys with ON DELETE CASCADE
ALTER TABLE IF EXISTS public.prices
    ADD CONSTRAINT prices_ticker_id_fkey FOREIGN KEY (ticker_id) REFERENCES public.tickers(ticker_id) ON DELETE CASCADE;
ALTER TABLE IF EXISTS public.indicator_values
    ADD CONSTRAINT indicator_values_ticker_id_fkey FOREIGN KEY (ticker_id) REFERENCES public.tickers(ticker_id) ON DELETE CASCADE;
ALTER TABLE IF EXISTS public.live_quotes
    ADD CONSTRAINT live_quotes_ticker_id_fkey FOREIGN KEY (ticker_id) REFERENCES public.tickers(ticker_id) ON DELETE CASCADE;
ALTER TABLE IF EXISTS public.strategy_runs
    ADD CONSTRAINT strategy_runs_ticker_id_fkey FOREIGN KEY (ticker_id) REFERENCES public.tickers(ticker_id) ON DELETE CASCADE;
ALTER TABLE IF EXISTS public.angel_one_scrips
    ADD CONSTRAINT angel_one_scrips_ticker_id_fkey FOREIGN KEY (ticker_id) REFERENCES public.tickers(ticker_id) ON DELETE CASCADE;
