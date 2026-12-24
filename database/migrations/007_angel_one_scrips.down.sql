DROP TABLE IF EXISTS public.angel_one_scrips CASCADE;

ALTER TABLE public.tickers
    DROP COLUMN IF EXISTS scrip_name;
