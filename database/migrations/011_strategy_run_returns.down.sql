ALTER TABLE IF EXISTS strategy_runs
    DROP COLUMN IF EXISTS invested_amount,
    DROP COLUMN IF EXISTS final_amount,
    DROP COLUMN IF EXISTS return_pct;
