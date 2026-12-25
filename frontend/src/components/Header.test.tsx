import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import Header from './Header';
import * as api from '../services/api';

vi.mock('../services/api', () => ({
    getCachedMarketHolidays: vi.fn(),
    getCachedSpecialSessions: vi.fn(),
}));

describe('Header Component', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    it('renders the header with the title, calendar, clock, and market status badge', async () => {
        vi.mocked(api.getCachedMarketHolidays).mockResolvedValueOnce([
            {
                id: 1,
                country: 'IN',
                holidayDate: '2026-01-01',
                name: 'New Year’s Day',
            },
        ]);
        vi.mocked(api.getCachedSpecialSessions).mockResolvedValueOnce([]);

        render(<Header />);

        const titleElement = screen.getByText('Alpha Flow Intraday');
        expect(titleElement).toBeInTheDocument();
        expect(titleElement).toHaveAttribute('id', 'app-title');

        const marketStatus = screen.getByText(/Market (Open|Closed)/i);
        expect(marketStatus).toBeInTheDocument();

        expect(screen.queryByText(/NSE:/i)).not.toBeInTheDocument();
        expect(screen.queryByText(/NYSE:/i)).not.toBeInTheDocument();

        await waitFor(() => {
            expect(api.getCachedMarketHolidays).toHaveBeenCalledTimes(1);
            expect(api.getCachedSpecialSessions).toHaveBeenCalledTimes(1);
        });
    });

    it('renders special session badge when an active special session is in progress', async () => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        // 2024-11-01 18:30:00 IST = 2024-11-01T13:00:00.000Z
        vi.setSystemTime(new Date('2024-11-01T13:00:00.000Z'));

        vi.mocked(api.getCachedMarketHolidays).mockResolvedValueOnce([]);
        vi.mocked(api.getCachedSpecialSessions).mockResolvedValueOnce([
            {
                id: 1,
                country: 'IN',
                sessionDate: '2024-11-01',
                sessionName: 'Diwali Muhurat Trading',
                sessionStartTime: '18:00:00',
                sessionEndTime: '19:00:00',
            },
        ]);

        render(<Header />);

        await waitFor(() => {
            expect(screen.getByText('Special Session • Diwali Muhurat Trading')).toBeInTheDocument();
        });
    });

    it('gracefully handles holiday and special session fetch failures', async () => {
        const consoleWarnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});
        vi.mocked(api.getCachedMarketHolidays).mockRejectedValueOnce(new Error('Network error'));
        vi.mocked(api.getCachedSpecialSessions).mockRejectedValueOnce(new Error('Network error'));

        render(<Header />);

        const titleElement = screen.getByText('Alpha Flow Intraday');
        expect(titleElement).toBeInTheDocument();

        const marketStatus = screen.getByText(/Market (Open|Closed)/i);
        expect(marketStatus).toBeInTheDocument();

        await waitFor(() => {
            expect(consoleWarnSpy).toHaveBeenCalledWith(
                'Failed to load market holidays in header:',
                expect.any(Error)
            );
            expect(consoleWarnSpy).toHaveBeenCalledWith(
                'Failed to load special trading sessions in header:',
                expect.any(Error)
            );
        });

        consoleWarnSpy.mockRestore();
    });

    it('renders Chart and Strategies tabs and invokes onSelectTab', async () => {
        vi.mocked(api.getCachedMarketHolidays).mockResolvedValueOnce([]);
        vi.mocked(api.getCachedSpecialSessions).mockResolvedValueOnce([]);
        const onSelectTab = vi.fn();

        render(<Header activeTab="chart" onSelectTab={onSelectTab} />);

        const chartTab = screen.getByRole('tab', { name: 'Chart' });
        const strategiesTab = screen.getByRole('tab', { name: 'Strategies' });
        expect(chartTab).toHaveAttribute('aria-selected', 'true');
        expect(strategiesTab).toHaveAttribute('aria-selected', 'false');

        fireEvent.click(strategiesTab);
        expect(onSelectTab).toHaveBeenCalledWith('strategies');

        await waitFor(() => {
            expect(api.getCachedMarketHolidays).toHaveBeenCalledTimes(1);
        });
    });
});
