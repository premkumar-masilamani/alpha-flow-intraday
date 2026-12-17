ALTER TABLE public.tickers
    ADD COLUMN IF NOT EXISTS ticker_type VARCHAR(20) NOT NULL DEFAULT 'STOCK';

UPDATE public.tickers
SET ticker_type = 'INDEX'
WHERE ticker_symbol IN ('NIFTY50', 'BANKNIFTY');
