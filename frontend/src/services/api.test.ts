import { describe, it, expect, vi, beforeEach } from 'vitest';
import axios from 'axios';
import {
  clearApiCaches,
  getCandleData,
  getIndicatorConfigs,
  getIndicatorSeries,
  getStrategies,
  getStrategyRuns,
  invalidateTickerCaches,
} from './api';

vi.mock('axios', () => ({
  default: {
    get: vi.fn(),
  },
}));

describe('API Caching (BoundedLruCache)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearApiCaches();
  });

  it('caches candle data and bypasses cache when forceFresh is true', async () => {
    const sample = [{ date: '2026-12-17T09:15:00+05:30', open: 100, high: 105, low: 99, close: 103, vol: 10 }];
    vi.mocked(axios.get).mockResolvedValue({ data: sample });

    const first = await getCandleData('NIFTY50', '15M', 0, 250);
    const second = await getCandleData('NIFTY50', '15M', 0, 250);
    expect(first).toEqual(sample);
    expect(second).toEqual(sample);
    expect(axios.get).toHaveBeenCalledTimes(1);

    await getCandleData('NIFTY50', '15M', 0, 250, true);
    expect(axios.get).toHaveBeenCalledTimes(2);
  });

  it('caches indicator configs and indicator series and supports invalidation', async () => {
    vi.mocked(axios.get)
      .mockResolvedValueOnce({
        data: [{ timeframe: '15M', type: 'SUPERTREND', source: 'CLOSE', params: 'multiplier=3,period=7', label: 'SuperTrend (7, 3)' }],
      })
      .mockResolvedValue({ data: [] });

    await getIndicatorConfigs();
    await getIndicatorConfigs();
    expect(axios.get).toHaveBeenCalledTimes(1);

    await getIndicatorSeries('NIFTY50', '15M', 0, 250);
    await getIndicatorSeries('NIFTY50', '15M', 0, 250);
    expect(axios.get).toHaveBeenCalledTimes(2);

    invalidateTickerCaches('NIFTY50');
    await getIndicatorSeries('NIFTY50', '15M', 0, 250);
    expect(axios.get).toHaveBeenCalledTimes(3);
  });

  it('fetches strategies and strategy runs with expected parameters', async () => {
    const strategies = [{ name: 'REVERSAL_4_1_1', tickerScope: 'BOTH', executionMode: 'BACKTEST_ONLY', backtestEligible: true, runCount: 5, latestEntryDate: '2026-12-24' }];
    const runsPage = { content: [], page: 0, size: 25, totalElements: 0, totalPages: 0 };

    vi.mocked(axios.get)
      .mockResolvedValueOnce({ data: strategies })
      .mockResolvedValueOnce({ data: runsPage });

    const stratRes = await getStrategies('RELIANCE.NS');
    expect(stratRes).toEqual(strategies);
    expect(axios.get).toHaveBeenNthCalledWith(1, expect.stringMatching(/\/api\/strategies$/), {
      params: { ticker: 'RELIANCE.NS' },
    });

    const runsRes = await getStrategyRuns('REVERSAL_4_1_1', 'RELIANCE.NS', 0, 25);
    expect(runsRes).toEqual(runsPage);
    expect(axios.get).toHaveBeenNthCalledWith(
      2,
      expect.stringMatching(/\/api\/strategies\/REVERSAL_4_1_1\/runs$/),
      {
        params: { ticker: 'RELIANCE.NS', page: 0, size: 25 },
      }
    );
  });
});
