TRUNCATE TABLE strategy_runs;

DROP INDEX IF EXISTS idx_strategy_runs_open;
DROP INDEX IF EXISTS idx_strategy_runs_lookup;

ALTER TABLE IF EXISTS strategy_runs
    DROP CONSTRAINT IF EXISTS uk_strategy_runs_trade,
    DROP COLUMN IF EXISTS entry_date,
    DROP COLUMN IF EXISTS exit_date,
    DROP COLUMN IF EXISTS direction,
    DROP COLUMN IF EXISTS entry_price,
    DROP COLUMN IF EXISTS exit_price,
    DROP COLUMN IF EXISTS status,
    ADD COLUMN IF NOT EXISTS session_date DATE NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uk_strategy_runs_session'
    ) THEN
        ALTER TABLE strategy_runs
            ADD CONSTRAINT uk_strategy_runs_session UNIQUE (strategy_name, ticker_id, session_date);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_strategy_runs_lookup
    ON strategy_runs (strategy_name, ticker_id, session_date DESC);
