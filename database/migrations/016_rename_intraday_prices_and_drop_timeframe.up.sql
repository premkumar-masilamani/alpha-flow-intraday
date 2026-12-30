-- Drop old constraint, index, and timeframe column from intraday_prices, then rename table to prices
ALTER TABLE IF EXISTS public.intraday_prices DROP CONSTRAINT IF EXISTS uk_intraday_prices;
DROP INDEX IF EXISTS public.idx_intraday_prices_lookup;
ALTER TABLE IF EXISTS public.intraday_prices DROP COLUMN IF EXISTS timeframe;
ALTER TABLE IF EXISTS public.intraday_prices RENAME COLUMN intraday_price_id TO price_id;
ALTER TABLE IF EXISTS public.intraday_prices RENAME TO prices;
ALTER SEQUENCE IF EXISTS public.intraday_prices_intraday_price_id_seq RENAME TO prices_price_id_seq;

ALTER TABLE public.prices ADD CONSTRAINT uk_prices UNIQUE (ticker_id, price_time);
CREATE INDEX IF NOT EXISTS idx_prices_lookup ON public.prices (ticker_id, price_time DESC);
