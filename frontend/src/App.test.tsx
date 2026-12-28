import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import App from './App';
import * as api from './services/api';
import type { DailyCandleData, IndicatorConfig, IndicatorSeries } from './services/api';

vi.mock('./services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./services/api')>();
  return {
    ...actual,
    getTickers: vi.fn(),
    getCandleData: vi.fn(),
    getIndicatorConfigs: vi.fn(),
    getIndicatorSeries: vi.fn(),
    getCachedMarketHolidays: vi.fn(),
    getCachedSpecialSessions: vi.fn(),
    getStrategies: vi.fn(),
    getStrategyRuns: vi.fn(),
  };
});

let lastOnLoadOlderData: (() => void) | undefined;

vi.mock('./components/Chart', () => ({
  default: ({
    data,
    indicators = [],
    enabled = new Set(),
    showVolume = false,
    onLoadOlderData,
  }: {
    data: DailyCandleData[];
    indicators?: IndicatorSeries[];
    enabled?: Set<string>;
    showVolume?: boolean;
    onLoadOlderData?: () => void;
  }) => {
    lastOnLoadOlderData = onLoadOlderData;
    return (
      <div
        data-testid="mock-chart"
        data-candle-count={data.length}
        data-indicator-count={indicators.length}
        data-enabled-count={enabled.size}
        data-show-volume={String(showVolume)}
      >
        Mock Chart ({data.length} candles)
        <button type="button" onClick={onLoadOlderData}>
          Trigger Load Older
        </button>
      </div>
    );
  },
}));

describe('App 15M Technical Chart View', () => {
  const sampleCandles: DailyCandleData[] = [
    {
      date: '2026-10-15T09:15:00+05:30',
      open: 22671.3,
      high: 22800.0,
      low: 22637.4,
      close: 22750.0,
      vol: 1000,
    },
    {
      date: '2026-10-16T09:15:00+05:30',
      open: 22750.0,
      high: 22850.0,
      low: 22700.0,
      close: 22810.0,
      vol: 1200,
    },
  ];

  const sampleConfigs: IndicatorConfig[] = [
    {
      timeframe: '15M',
      type: 'SUPERTREND',
      source: 'CLOSE',
      params: 'multiplier=3,period=7',
      label: 'SuperTrend (7, 3)',
    },
    {
      timeframe: '15M',
      type: 'SUPERTREND',
      source: 'CLOSE',
      params: 'multiplier=1,period=21',
      label: 'SuperTrend (21, 1)',
    },
    {
      timeframe: '15M',
      type: 'SUPERTREND',
      source: 'CLOSE',
      params: 'multiplier=2,period=14',
      label: 'SuperTrend (14, 2)',
    },
  ];

  const sampleSeries: IndicatorSeries[] = sampleConfigs.map((cfg) => ({
    type: cfg.type,
    source: cfg.source,
    params: cfg.params,
    label: cfg.label,
    points: [
      {
        date: '2026-10-16T09:15:00+05:30',
        values: { v: 22700, d: 1 },
      },
    ],
  }));

  beforeEach(() => {
    vi.clearAllMocks();
    lastOnLoadOlderData = undefined;
    window.history.replaceState({}, '', '/?ticker=NIFTY50');

    vi.mocked(api.getTickers).mockResolvedValue([
      { id: 1, symbol: 'NIFTY50', name: 'NIFTY 50' },
    ]);
    vi.mocked(api.getCachedMarketHolidays).mockResolvedValue([]);
    vi.mocked(api.getCachedSpecialSessions).mockResolvedValue([]);
    vi.mocked(api.getIndicatorConfigs).mockResolvedValue(sampleConfigs);
    vi.mocked(api.getCandleData).mockResolvedValue(sampleCandles);
    vi.mocked(api.getIndicatorSeries).mockResolvedValue(sampleSeries);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('renders 15M technical chart with all 3 SuperTrend pills enabled and no date traversal buttons', async () => {
    render(<App />);

    await waitFor(() => {
      expect(screen.getByTestId('mock-chart')).toBeInTheDocument();
    });

    expect(screen.getByText('15M Timeframe')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'SuperTrend (7, 3)' })).toHaveAttribute(
      'aria-pressed',
      'true'
    );
    expect(screen.getByRole('button', { name: 'SuperTrend (21, 1)' })).toHaveAttribute(
      'aria-pressed',
      'true'
    );
    expect(screen.getByRole('button', { name: 'SuperTrend (14, 2)' })).toHaveAttribute(
      'aria-pressed',
      'true'
    );

    const volumeBtn = screen.getByRole('button', { name: 'Volume' });
    expect(volumeBtn).toHaveAttribute('aria-pressed', 'false');
    expect(screen.getByTestId('mock-chart')).toHaveAttribute('data-show-volume', 'false');
    fireEvent.click(volumeBtn);
    expect(volumeBtn).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByTestId('mock-chart')).toHaveAttribute('data-show-volume', 'true');

    expect(screen.queryByRole('button', { name: /previous day/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /next day/i })).not.toBeInTheDocument();
  });

  it('toggles SuperTrend indicators and loads older pages on scroll-back', async () => {
    const fullPage = Array.from({ length: 250 }, (_, i) => ({
      date: `2026-10-16T09:15:00+05:30`.replace('09:15', `09:${String(i % 60).padStart(2, '0')}`),
      open: 22700 + i,
      high: 22710 + i,
      low: 22690 + i,
      close: 22705 + i,
      vol: 1000,
    }));
    vi.mocked(api.getCandleData)
      .mockResolvedValueOnce(fullPage)
      .mockResolvedValueOnce([
        {
          date: '2026-10-14T09:15:00+05:30',
          open: 22500,
          high: 22550,
          low: 22480,
          close: 22520,
          vol: 900,
        },
      ]);

    render(<App />);

    await waitFor(() => {
      expect(screen.getByTestId('mock-chart')).toHaveAttribute('data-enabled-count', '3');
    });

    fireEvent.click(screen.getByRole('button', { name: 'SuperTrend (7, 3)' }));
    expect(screen.getByTestId('mock-chart')).toHaveAttribute('data-enabled-count', '2');

    expect(lastOnLoadOlderData).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: /trigger load older/i }));

    await waitFor(() => {
      expect(api.getCandleData).toHaveBeenCalledWith('NIFTY50', '15M', 1, 250);
    });
  });

  it('switches to Strategies tab while retaining ticker sidebar', async () => {
    vi.mocked(api.getStrategies).mockResolvedValueOnce([
      {
        name: 'REVERSAL_4_1_1',
        tickerScope: 'BOTH',
        replayEligible: true,
        runCount: 1,
        firstEntryDate: '2026-12-24',
        latestEntryDate: '2026-12-24',
        latestExitDate: null,
        latestFinalAmount: null,
        totalReturnPct: null,
        cagrPct: null,
      },
    ]);
    vi.mocked(api.getStrategyRuns).mockResolvedValueOnce({
      content: [
        {
          id: 1,
          strategyName: 'REVERSAL_4_1_1',
          tickerSymbol: 'NIFTY50',
          entryDate: '2026-12-24',
          exitDate: null,
          direction: 'LONG',
          entryPrice: 24100.0,
          exitPrice: null,
          investedAmount: 100000,
          finalAmount: null,
          notification: true,
          state: { matchedPattern: '4R -> 1G -> 1R' },
        },
      ],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    });

    render(<App />);

    await waitFor(() => {
      expect(screen.getByTestId('mock-chart')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('tab', { name: 'Strategies' }));

    await waitFor(() => {
      expect(api.getStrategies).toHaveBeenCalledWith('NIFTY50');
      expect(screen.getByRole('heading', { name: 'REVERSAL_4_1_1' })).toBeInTheDocument();
      expect(screen.getByText('matchedPattern')).toBeInTheDocument();
    });

    expect(screen.getByText('NIFTY 50')).toBeInTheDocument();
  });
});
