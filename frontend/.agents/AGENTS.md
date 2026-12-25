# Frontend Module Knowledge & Guidelines

## Tech Stack
- React 19, TypeScript 5.7, Vite 8, TailwindCSS 4, Lucide React, Lightweight Charts 5.
- Dev server runs on port `5176` (proxying `/api` to `http://localhost:8081`).

## Architecture & Layout
- Two-tab Intraday dashboard (`Chart` and `Strategies`) in `Header`, sharing the left ticker `Sidebar`.
- `Chart` tab displays the 15-minute candlestick chart, `PriceSummaryBanner`, and `IndicatorControls` for the selected ticker.
- `Strategies` tab displays an inner strategy list (skipping strategies with zero runs) and paginated `strategy_runs` with a formatted JSONB `state` table.
- Async view components use request-ID `useRef` guards to ignore stale responses when the user switches tickers or strategies rapidly.

## Quality Standards
- `npm run lint` and `npm run build` must pass with zero errors.
