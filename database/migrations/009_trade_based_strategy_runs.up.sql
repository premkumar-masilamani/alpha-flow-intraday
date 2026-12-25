TRUNCATE TABLE strategy_runs;

DROP INDEX IF EXISTS idx_strategy_runs_lookup;
DROP INDEX IF EXISTS idx_strategy_runs_open;

ALTER TABLE IF EXISTS strategy_runs
    DROP CONSTRAINT IF EXISTS uk_strategy_runs_session,
    DROP COLUMN IF EXISTS session_date,
    ADD COLUMN IF NOT EXISTS entry_date DATE NOT NULL,
    ADD COLUMN IF NOT EXISTS exit_date DATE NULL,
    ADD COLUMN IF NOT EXISTS direction VARCHAR(10) NOT NULL,
    ADD COLUMN IF NOT EXISTS entry_price NUMERIC(18, 4) NOT NULL,
    ADD COLUMN IF NOT EXISTS exit_price NUMERIC(18, 4) NULL,
    ADD COLUMN IF NOT EXISTS status VARCHAR(10) NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uk_strategy_runs_trade'
    ) THEN
        ALTER TABLE strategy_runs
            ADD CONSTRAINT uk_strategy_runs_trade UNIQUE (strategy_name, ticker_id, entry_date, direction);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_strategy_runs_lookup
    ON strategy_runs (strategy_name, ticker_id, entry_date DESC);

CREATE INDEX IF NOT EXISTS idx_strategy_runs_open
    ON strategy_runs (strategy_name, ticker_id)
    WHERE status = 'OPEN';
