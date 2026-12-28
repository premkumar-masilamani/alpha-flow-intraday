CREATE INDEX IF NOT EXISTS idx_strategy_runs_closed
    ON strategy_runs (strategy_name, ticker_id, exit_date DESC, strategy_run_id DESC)
    WHERE exit_date IS NOT NULL;
