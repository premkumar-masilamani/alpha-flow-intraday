import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StrategiesView from './StrategiesView';
import * as api from '../services/api';

vi.mock('../services/api', () => ({
  getStrategies: vi.fn(),
  getStrategyRuns: vi.fn(),
}));

describe('StrategiesView Component', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('shows prompt when no ticker is selected', () => {
    render(<StrategiesView selectedTicker={null} />);
    expect(
      screen.getByText('Select a ticker from the sidebar to view strategy runs')
    ).toBeInTheDocument();
  });

  it('shows empty state when ticker has zero strategies with runs', async () => {
    vi.mocked(api.getStrategies).mockResolvedValueOnce([]);

    render(<StrategiesView selectedTicker="TCS.NS" />);

    await waitFor(() => {
      expect(screen.getByText('No Strategy Runs Available')).toBeInTheDocument();
      expect(
        screen.getByText('No strategies have recorded runs for TCS.NS.')
      ).toBeInTheDocument();
    });
  });

  it('selects first available strategy by default and renders runs and state key-value table', async () => {
    vi.mocked(api.getStrategies).mockResolvedValueOnce([
      {
        name: 'REVERSAL_4_1_1',
        tickerScope: 'BOTH',
        replayEligible: true,
        runCount: 2,
        latestEntryDate: '2026-12-24',
      },
      {
        name: 'INTRADAY_70P_BOUNCE',
        tickerScope: 'INDICES',
        replayEligible: false,
        runCount: 1,
        latestEntryDate: '2026-12-23',
      },
    ]);

    vi.mocked(api.getStrategyRuns).mockResolvedValueOnce({
      content: [
        {
          id: 101,
          strategyName: 'REVERSAL_4_1_1',
          tickerSymbol: 'RELIANCE.NS',
          entryDate: '2026-12-24',
          exitDate: null,
          direction: 'LONG',
          entryPrice: 1250.5,
          exitPrice: null,
          status: 'OPEN',
          notification: true,
          state: {
            matchedDirection: 'LONG',
            streakCount: 4,
            priorDayColors: ['R', 'R', 'R', 'R', 'G'],
          },
          updatedAt: '2026-12-24T15:20:00+05:30',
        },
      ],
      page: 0,
      size: 25,
      totalElements: 2,
      totalPages: 1,
    });

    render(<StrategiesView selectedTicker="RELIANCE.NS" />);

    await waitFor(() => {
      expect(api.getStrategies).toHaveBeenCalledWith('RELIANCE.NS');
      expect(api.getStrategyRuns).toHaveBeenCalledWith('REVERSAL_4_1_1', 'RELIANCE.NS', 0, 25);
    });

    expect(screen.getByText('Entry Date')).toBeInTheDocument();
    expect(screen.getByText('Exit Date')).toBeInTheDocument();
    expect(screen.getByText('1250.50')).toBeInTheDocument();
    expect(screen.getByText('OPEN')).toBeInTheDocument();
    expect(screen.getByText('matchedDirection')).toBeInTheDocument();
    expect(screen.getAllByText('LONG').length).toBeGreaterThanOrEqual(2);
    expect(screen.getByText('R, R, R, R, G')).toBeInTheDocument();
    expect(screen.getByText('Sent')).toBeInTheDocument();
  });

  it('refreshes strategies and runs when ticker changes', async () => {
    vi.mocked(api.getStrategies)
      .mockResolvedValueOnce([
        {
          name: 'REVERSAL_4_1_1',
          tickerScope: 'BOTH',
          replayEligible: true,
          runCount: 1,
          latestEntryDate: '2026-12-24',
        },
      ])
      .mockResolvedValueOnce([
        {
          name: 'INTRADAY_70P_BOUNCE',
          tickerScope: 'INDICES',
          replayEligible: false,
          runCount: 3,
          latestEntryDate: '2026-12-24',
        },
      ]);

    vi.mocked(api.getStrategyRuns)
      .mockResolvedValueOnce({
        content: [],
        page: 0,
        size: 25,
        totalElements: 0,
        totalPages: 0,
      })
      .mockResolvedValueOnce({
        content: [
          {
            id: 202,
            strategyName: 'INTRADAY_70P_BOUNCE',
            tickerSymbol: 'NIFTY50',
            entryDate: '2026-12-24',
            exitDate: '2026-12-24',
            direction: 'BEAR',
            entryPrice: 24150.25,
            exitPrice: 24090.5,
            status: 'CLOSED',
            notification: false,
            state: { entryTime: '2026-12-24T10:15:00+05:30' },
            updatedAt: '2026-12-24T15:16:00+05:30',
          },
        ],
        page: 0,
        size: 25,
        totalElements: 3,
        totalPages: 1,
      });

    const { rerender } = render(<StrategiesView selectedTicker="RELIANCE.NS" />);

    await waitFor(() => {
      expect(api.getStrategies).toHaveBeenCalledWith('RELIANCE.NS');
      expect(api.getStrategyRuns).toHaveBeenCalledWith('REVERSAL_4_1_1', 'RELIANCE.NS', 0, 25);
    });

    rerender(<StrategiesView selectedTicker="NIFTY50" />);

    await waitFor(() => {
      expect(api.getStrategies).toHaveBeenCalledWith('NIFTY50');
      expect(api.getStrategyRuns).toHaveBeenCalledWith('INTRADAY_70P_BOUNCE', 'NIFTY50', 0, 25);
      expect(screen.getByText('entryTime')).toBeInTheDocument();
      expect(screen.getByText('24090.50')).toBeInTheDocument();
    });
  });

  it('handles strategy fetch error and retries successfully', async () => {
    vi.mocked(api.getStrategies)
      .mockRejectedValueOnce(new Error('Network error'))
      .mockResolvedValueOnce([]);

    render(<StrategiesView selectedTicker="RELIANCE.NS" />);

    await waitFor(() => {
      expect(screen.getByText('Failed to load strategies for RELIANCE.NS.')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));

    await waitFor(() => {
      expect(screen.getByText('No Strategy Runs Available')).toBeInTheDocument();
    });
  });
});
