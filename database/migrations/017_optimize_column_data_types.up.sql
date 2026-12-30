-- Drop foreign keys referencing tickers(ticker_id) before altering column types
ALTER TABLE IF EXISTS public.prices DROP CONSTRAINT IF EXISTS intraday_prices_ticker_id_fkey;
ALTER TABLE IF EXISTS public.prices DROP CONSTRAINT IF EXISTS prices_ticker_id_fkey;
ALTER TABLE IF EXISTS public.indicator_values DROP CONSTRAINT IF EXISTS indicator_values_ticker_id_fkey;
ALTER TABLE IF EXISTS public.live_quotes DROP CONSTRAINT IF EXISTS live_quotes_ticker_id_fkey;
ALTER TABLE IF EXISTS public.strategy_runs DROP CONSTRAINT IF EXISTS strategy_runs_ticker_id_fkey;
ALTER TABLE IF EXISTS public.angel_one_scrips DROP CONSTRAINT IF EXISTS angel_one_scrips_ticker_id_fkey;

-- Alter tickers primary key and string column lengths
ALTER TABLE IF EXISTS public.tickers
    ALTER COLUMN ticker_id TYPE SMALLINT,
    ALTER COLUMN ticker_symbol TYPE VARCHAR(20),
    ALTER COLUMN ticker_name TYPE VARCHAR(100),
    ALTER COLUMN token TYPE VARCHAR(20),
    ALTER COLUMN scrip_symbol TYPE VARCHAR(20),
    ALTER COLUMN ticker_type TYPE VARCHAR(10);
ALTER SEQUENCE IF EXISTS public.tickers_ticker_id_seq AS SMALLINT;

-- Alter small-table primary keys to SMALLINT
ALTER TABLE IF EXISTS public.market_holidays
    ALTER COLUMN market_holiday_id TYPE SMALLINT;
ALTER SEQUENCE IF EXISTS public.market_holidays_market_holiday_id_seq AS SMALLINT;

ALTER TABLE IF EXISTS public.special_trading_sessions
    ALTER COLUMN special_trading_session_id TYPE SMALLINT;
ALTER SEQUENCE IF EXISTS public.special_trading_sessions_special_trading_session_id_seq AS SMALLINT;

ALTER TABLE IF EXISTS public.indicator_definitions
    ALTER COLUMN indicator_definition_id TYPE SMALLINT;
ALTER SEQUENCE IF EXISTS public.indicator_definitions_indicator_definition_id_seq AS SMALLINT;

-- Alter prices: PK to INTEGER, ticker_id to SMALLINT, OHLC to INTEGER paise, volume to INTEGER
ALTER TABLE IF EXISTS public.prices
    ALTER COLUMN price_id TYPE INTEGER,
    ALTER COLUMN ticker_id TYPE SMALLINT,
    ALTER COLUMN price_open TYPE INTEGER USING ROUND(price_open * 100)::INTEGER,
    ALTER COLUMN price_high TYPE INTEGER USING ROUND(price_high * 100)::INTEGER,
    ALTER COLUMN price_low TYPE INTEGER USING ROUND(price_low * 100)::INTEGER,
    ALTER COLUMN price_close TYPE INTEGER USING ROUND(price_close * 100)::INTEGER,
    ALTER COLUMN volume TYPE INTEGER USING TRUNC(volume)::INTEGER;
ALTER SEQUENCE IF EXISTS public.prices_price_id_seq AS INTEGER;

-- Alter indicator_values: ticker_id to SMALLINT
ALTER TABLE IF EXISTS public.indicator_values
    ALTER COLUMN ticker_id TYPE SMALLINT;

-- Alter live_quotes: PK and ticker_id to SMALLINT, OHLC to INTEGER paise, change_percent to NUMERIC(7, 4)
ALTER TABLE IF EXISTS public.live_quotes
    ALTER COLUMN live_quote_id TYPE SMALLINT,
    ALTER COLUMN ticker_id TYPE SMALLINT,
    ALTER COLUMN ltp TYPE INTEGER USING ROUND(ltp * 100)::INTEGER,
    ALTER COLUMN high TYPE INTEGER USING ROUND(high * 100)::INTEGER,
    ALTER COLUMN low TYPE INTEGER USING ROUND(low * 100)::INTEGER,
    ALTER COLUMN close TYPE INTEGER USING ROUND(close * 100)::INTEGER,
    ALTER COLUMN open TYPE INTEGER USING ROUND(open * 100)::INTEGER,
    ALTER COLUMN change_percent TYPE NUMERIC(7, 4);
ALTER SEQUENCE IF EXISTS public.live_quotes_live_quote_id_seq AS SMALLINT;

-- Alter strategy_runs: PK to INTEGER, ticker_id to SMALLINT, strategy_name to VARCHAR(50), prices/amounts to NUMERIC(12, 2)
ALTER TABLE IF EXISTS public.strategy_runs
    ALTER COLUMN strategy_run_id TYPE INTEGER,
    ALTER COLUMN ticker_id TYPE SMALLINT,
    ALTER COLUMN strategy_name TYPE VARCHAR(50),
    ALTER COLUMN entry_price TYPE NUMERIC(12, 2),
    ALTER COLUMN exit_price TYPE NUMERIC(12, 2),
    ALTER COLUMN invested_amount TYPE NUMERIC(12, 2),
    ALTER COLUMN final_amount TYPE NUMERIC(12, 2);
ALTER SEQUENCE IF EXISTS public.strategy_runs_strategy_run_id_seq AS INTEGER;

-- Alter angel_one_scrips: PK to INTEGER, ticker_id and lot_size to SMALLINT, tightened NUMERIC and VARCHAR bounds
ALTER TABLE IF EXISTS public.angel_one_scrips
    ALTER COLUMN scrip_id TYPE INTEGER,
    ALTER COLUMN ticker_id TYPE SMALLINT,
    ALTER COLUMN lot_size TYPE SMALLINT,
    ALTER COLUMN strike_price TYPE NUMERIC(10, 2),
    ALTER COLUMN tick_size TYPE NUMERIC(6, 2),
    ALTER COLUMN token TYPE VARCHAR(20),
    ALTER COLUMN symbol TYPE VARCHAR(50),
    ALTER COLUMN name TYPE VARCHAR(20),
    ALTER COLUMN instrument_type TYPE VARCHAR(10),
    ALTER COLUMN exchange TYPE VARCHAR(10);
ALTER SEQUENCE IF EXISTS public.angel_one_scrips_scrip_id_seq AS INTEGER;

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
