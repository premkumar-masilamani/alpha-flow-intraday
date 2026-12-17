import { render, screen } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Chart from './Chart';
import {
  toChartTime,
  sanitizeAndOrderCandles,
  sanitizeIndicatorPoints,
} from '../utils/chartHelpers';
import {
  indicatorKey,
  type DailyCandleData,
  type IndicatorSeries,
} from '../services/api';

describe('Chart Component & Candle/Indicator Sanitization', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe('toChartTime', () => {
    it('converts date strings to valid epoch timestamps based on Indian market time', () => {
      const time = toChartTime('2026-11-20T09:15:00+05:30');
      expect(typeof time).toBe('number');
      expect(Number.isFinite(time)).toBe(true);
      expect(time).toBeGreaterThan(0);
    });

    it('returns NaN for invalid or empty date strings', () => {
      expect(toChartTime('')).toBeNaN();
      expect(toChartTime('invalid-date')).toBeNaN();
    });
  });

  describe('sanitizeAndOrderCandles', () => {
    it('filters out candles with invalid/NaN price values or timestamps', () => {
      const dirtyCandles: DailyCandleData[] = [
        { date: 'invalid', open: 100, high: 110, low: 90, close: 105, vol: 10 },
        { date: '2026-11-20T09:15:00+05:30', open: NaN, high: 110, low: 90, close: 105, vol: 10 },
        { date: '2026-11-20T09:30:00+05:30', open: 100, high: 110, low: 90, close: 105, vol: 10 },
      ];

      const clean = sanitizeAndOrderCandles(dirtyCandles);
      expect(clean.length).toBe(1);
      expect(clean[0].open).toBe(100);
    });

    it('sorts and deduplicates candles into strictly ascending time order', () => {
      const duplicateCandles: DailyCandleData[] = [
        { date: '2026-11-20T09:30:00+05:30', open: 104, high: 110, low: 103, close: 109, vol: 30 },
        { date: '2026-11-20T09:15:00+05:30', open: 100, high: 105, low: 99, close: 102, vol: 10 },
        { date: '2026-11-20T09:15:00+05:30', open: 100, high: 108, low: 98, close: 104, vol: 25 },
      ];

      const deduplicated = sanitizeAndOrderCandles(duplicateCandles);
      expect(deduplicated.length).toBe(2);
      expect(deduplicated[0].high).toBe(108);
      expect(deduplicated[0].low).toBe(98);
      expect(deduplicated[0].close).toBe(104);
      expect(deduplicated[0].vol).toBe(25);
    });
  });

  describe('sanitizeIndicatorPoints', () => {
    it('filters invalid points, sorts ascending, and deduplicates timestamps', () => {
      const points = sanitizeIndicatorPoints([
        { date: 'invalid', values: { value: 100, direction: 1 } },
        { date: '2026-11-20T09:30:00+05:30', values: { value: 25919.7, direction: 1 } },
        { date: '2026-11-20T09:15:00+05:30', values: { value: 25877.3, direction: -1 } },
      ]);
      expect(points.length).toBe(2);
      expect(points[0].value).toBe(25877.3);
      expect(points[0].direction).toBe(-1);
      expect(points[1].value).toBe(25919.7);
      expect(points[1].direction).toBe(1);
    });
  });

  describe('Chart component rendering', () => {
    it('renders container, SuperTrend legend, and reset zoom button without crashing', () => {
      const sampleCandles: DailyCandleData[] = [
        { date: '2026-11-20T09:15:00+05:30', open: 22000, high: 22100, low: 21950, close: 22050, vol: 500 },
        { date: '2026-11-20T09:30:00+05:30', open: 22050, high: 22150, low: 22000, close: 22120, vol: 600 },
      ];
      const stSeries: IndicatorSeries[] = [
        {
          type: 'SUPERTREND',
          source: 'CLOSE',
          params: 'multiplier=3,period=7',
          label: 'SuperTrend (7, 3)',
          points: [
            { date: '2026-11-20T09:15:00+05:30', values: { value: 21900, direction: 1 } },
            { date: '2026-11-20T09:30:00+05:30', values: { value: 21950.5, direction: 1 } },
          ],
        },
        {
          type: 'SMA',
          source: 'VOLUME',
          params: 'period=20',
          label: 'Vol (20)',
          points: [
            { date: '2026-11-20T09:15:00+05:30', values: { value: 550 } },
          ],
        },
      ];
      const enabled = new Set([indicatorKey(stSeries[0])]);

      const { rerender } = render(
        <Chart
          data={sampleCandles}
          indicators={stSeries}
          enabled={enabled}
          symbol="NIFTY50"
          timeframe="15M"
          onLoadOlderData={vi.fn()}
          showVolume={false}
        />
      );

      expect(screen.getByRole('button', { name: /reset zoom/i })).toBeInTheDocument();
      expect(screen.getByText('SuperTrend (7, 3) - 21950.50')).toBeInTheDocument();
      expect(screen.queryByText('Vol (20) - 550.00')).not.toBeInTheDocument();

      rerender(
        <Chart
          data={sampleCandles}
          indicators={stSeries}
          enabled={enabled}
          symbol="NIFTY50"
          timeframe="15M"
          onLoadOlderData={vi.fn()}
          showVolume={true}
        />
      );
      expect(screen.getByText('Vol (20) - 550.00')).toBeInTheDocument();
    });
  });
});
