import { describe, it, expect } from 'vitest';
import { getDayNonTradingReason, getMarketStatus } from './marketStatus';
import type { MarketHoliday, SpecialTradingSession } from '../services/api';

describe('marketStatus', () => {
    const holidays: MarketHoliday[] = [
        {
            id: 1,
            country: 'IN',
            holidayDate: '2026-01-26',
            name: 'Republic Day',
        },
    ];

    const specialSessions: SpecialTradingSession[] = [
        {
            id: 1,
            country: 'IN',
            sessionDate: '2024-11-01',
            sessionName: 'Diwali Muhurat Trading',
            sessionStartTime: '18:00:00',
            sessionEndTime: '19:00:00',
        },
        {
            id: 2,
            country: 'IN',
            sessionDate: '2026-11-08',
            sessionName: 'Diwali Muhurat Trading',
            sessionStartTime: '14:20:00',
            sessionEndTime: '15:30:00',
        },
    ];

    it('returns OPEN during regular NSE hours on a normal weekday', () => {
        // 2026-10-07 11:00 IST = 05:30 UTC
        const status = getMarketStatus(new Date('2026-10-07T05:30:00.000Z'), 'IN', holidays, specialSessions);
        expect(status.isOpen).toBe(true);
        expect(status.isSpecialSession).toBe(false);
        expect(status.statusType).toBe('OPEN');
    });

    it('returns SPECIAL_SESSION when inside an evening special session window', () => {
        // 2024-11-01 18:30 IST = 13:00 UTC
        const status = getMarketStatus(new Date('2024-11-01T13:00:00.000Z'), 'IN', holidays, specialSessions);
        expect(status.isOpen).toBe(true);
        expect(status.isSpecialSession).toBe(true);
        expect(status.statusType).toBe('SPECIAL_SESSION');
        expect(status.sessionName).toBe('Diwali Muhurat Trading');
        expect(status.displayMessage).toBe('Special Session • Diwali Muhurat Trading (18:00 - 19:00 IST)');
    });

    it('returns SPECIAL_SESSION on a weekend when a weekend special session is open', () => {
        // Sunday 2026-11-08 14:45 IST = 09:15 UTC
        const status = getMarketStatus(new Date('2026-11-08T09:15:00.000Z'), 'IN', holidays, specialSessions);
        expect(status.isOpen).toBe(true);
        expect(status.isSpecialSession).toBe(true);
        expect(status.statusType).toBe('SPECIAL_SESSION');
    });

    it('returns closed with special session name outside special session hours', () => {
        // 2024-11-01 11:00 IST = 05:30 UTC (normal daytime, but closed on Muhurat day)
        const status = getMarketStatus(new Date('2024-11-01T05:30:00.000Z'), 'IN', holidays, specialSessions);
        expect(status.isOpen).toBe(false);
        expect(status.isSpecialSession).toBe(true);
        expect(status.statusType).toBe('PRE_MARKET');
        expect(status.displayMessage).toBe('Closed • Diwali Muhurat Trading (18:00 - 19:00 IST)');
    });

    it('returns HOLIDAY on a market holiday', () => {
        const status = getMarketStatus(new Date('2026-01-26T05:30:00.000Z'), 'IN', holidays, specialSessions);
        expect(status.isOpen).toBe(false);
        expect(status.statusType).toBe('HOLIDAY');
        expect(status.holidayName).toBe('Republic Day');
    });

    it('treats weekend special session date as a trading day in getDayNonTradingReason', () => {
        expect(getDayNonTradingReason('2026-11-08', 'IN', holidays, specialSessions)).toBeNull();
        expect(getDayNonTradingReason('2026-10-10', 'IN', holidays, specialSessions)).toEqual({
            type: 'WEEKEND',
            label: 'Saturday',
        });
        expect(getDayNonTradingReason('2026-01-26', 'IN', holidays, specialSessions)).toEqual({
            type: 'HOLIDAY',
            label: 'Republic Day',
        });
    });
});
