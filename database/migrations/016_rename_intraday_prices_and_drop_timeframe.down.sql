-- Restore intraday_prices table, sequence, timeframe column, and original constraints
DROP INDEX IF EXISTS public.idx_prices_lookup;
ALTER TABLE IF EXISTS public.prices DROP CONSTRAINT IF EXISTS uk_prices;
ALTER SEQUENCE IF EXISTS public.prices_price_id_seq RENAME TO intraday_prices_intraday_price_id_seq;
ALTER TABLE IF EXISTS public.prices RENAME TO intraday_prices;
ALTER TABLE IF EXISTS public.intraday_prices RENAME COLUMN price_id TO intraday_price_id;
ALTER TABLE IF EXISTS public.intraday_prices ADD COLUMN IF NOT EXISTS timeframe VARCHAR(20) NOT NULL DEFAULT '15M';

ALTER TABLE public.intraday_prices ADD CONSTRAINT uk_intraday_prices UNIQUE (ticker_id, timeframe, price_time);
CREATE INDEX IF NOT EXISTS idx_intraday_prices_lookup ON public.intraday_prices (ticker_id, timeframe, price_time DESC);
