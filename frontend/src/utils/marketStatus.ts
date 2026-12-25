import type { MarketHoliday, SpecialTradingSession } from '../services/api';

export type MarketCountry = 'IN';
export type MarketStatusType =
    | 'OPEN'
    | 'SPECIAL_SESSION'
    | 'HOLIDAY'
    | 'WEEKEND'
    | 'PRE_MARKET'
    | 'AFTER_HOURS';

export interface MarketStatus {
    country: MarketCountry;
    exchange: 'NSE';
    isOpen: boolean;
    isSpecialSession: boolean;
    statusType: MarketStatusType;
    holidayName: string | null;
    sessionName: string | null;
    displayMessage: string;
}

interface MarketConfig {
    timeZone: string;
    exchange: 'NSE';
    startHour: number;
    startMinute: number;
    endHour: number;
    endMinute: number;
    tzAbbreviation: string;
}

const MARKET_CONFIGS: Record<MarketCountry, MarketConfig> = {
    IN: {
        timeZone: 'Asia/Kolkata',
        exchange: 'NSE',
        startHour: 9,
        startMinute: 15,
        endHour: 15,
        endMinute: 30,
        tzAbbreviation: 'IST',
    },
};

const parseTimeToMinutes = (timeStr: string): { hour: number; minute: number; minutes: number } => {
    const [hourStr = '0', minuteStr = '0'] = timeStr.split(':');
    const hour = parseInt(hourStr, 10);
    const minute = parseInt(minuteStr, 10);
    return { hour, minute, minutes: hour * 60 + minute };
};

export const getMarketParts = (date: Date, timeZone: string) => {
    const formatter = new Intl.DateTimeFormat('en-US', {
        timeZone,
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
        weekday: 'short',
        hourCycle: 'h23',
    });
    const parts = formatter.formatToParts(date);
    const getPart = (type: string) => parts.find((p) => p.type === type)?.value || '';

    const year = getPart('year');
    const month = getPart('month');
    const day = getPart('day');
    const hour = parseInt(getPart('hour'), 10);
    const minute = parseInt(getPart('minute'), 10);
    const weekday = getPart('weekday');
    const dateKey = `${year}-${month}-${day}`;

    return { year, month, day, hour, minute, weekday, dateKey };
};

export const getMarketStatus = (
    now: Date,
    country: MarketCountry,
    holidays: MarketHoliday[],
    specialSessions: SpecialTradingSession[] = []
): MarketStatus => {
    const config = MARKET_CONFIGS[country];
    const { hour, minute, weekday, dateKey } = getMarketParts(now, config.timeZone);

    const padTime = (h: number, m: number) =>
        `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;

    const currentMinutes = hour * 60 + minute;

    // 1. Special trading session check (takes precedence over weekends and holidays)
    const specialSession = specialSessions.find(
        (s) => s.country === country && s.sessionDate === dateKey
    );
    if (specialSession) {
        const start = parseTimeToMinutes(specialSession.sessionStartTime);
        const end = parseTimeToMinutes(specialSession.sessionEndTime);
        const specialHoursStr = `${padTime(start.hour, start.minute)} - ${padTime(end.hour, end.minute)} ${config.tzAbbreviation}`;

        if (currentMinutes >= start.minutes && currentMinutes < end.minutes) {
            return {
                country,
                exchange: config.exchange,
                isOpen: true,
                isSpecialSession: true,
                statusType: 'SPECIAL_SESSION',
                holidayName: null,
                sessionName: specialSession.sessionName,
                displayMessage: `Special Session • ${specialSession.sessionName} (${specialHoursStr})`,
            };
        }

        const statusType: MarketStatusType =
            currentMinutes < start.minutes ? 'PRE_MARKET' : 'AFTER_HOURS';
        return {
            country,
            exchange: config.exchange,
            isOpen: false,
            isSpecialSession: true,
            statusType,
            holidayName: null,
            sessionName: specialSession.sessionName,
            displayMessage: `Closed • ${specialSession.sessionName} (${specialHoursStr})`,
        };
    }

    const sessionHoursStr = `${padTime(config.startHour, config.startMinute)} - ${padTime(config.endHour, config.endMinute)} ${config.tzAbbreviation}`;
    const openTimeStr = `${padTime(config.startHour, config.startMinute)} ${config.tzAbbreviation}`;

    // 2. Weekend check
    if (weekday === 'Sat' || weekday === 'Sun') {
        return {
            country,
            exchange: config.exchange,
            isOpen: false,
            isSpecialSession: false,
            statusType: 'WEEKEND',
            holidayName: null,
            sessionName: null,
            displayMessage: 'Closed • Weekend',
        };
    }

    // 3. Holiday check
    const holidayMatch = holidays.find(
        (h) => h.country === country && h.holidayDate === dateKey
    );
    if (holidayMatch) {
        return {
            country,
            exchange: config.exchange,
            isOpen: false,
            isSpecialSession: false,
            statusType: 'HOLIDAY',
            holidayName: holidayMatch.name,
            sessionName: null,
            displayMessage: `Closed • ${holidayMatch.name}`,
        };
    }

    // 4. Regular trading day session hours check
    const startMinutes = config.startHour * 60 + config.startMinute;
    const endMinutes = config.endHour * 60 + config.endMinute;

    if (currentMinutes >= startMinutes && currentMinutes < endMinutes) {
        return {
            country,
            exchange: config.exchange,
            isOpen: true,
            isSpecialSession: false,
            statusType: 'OPEN',
            holidayName: null,
            sessionName: null,
            displayMessage: `Open (${sessionHoursStr})`,
        };
    }

    if (currentMinutes < startMinutes) {
        return {
            country,
            exchange: config.exchange,
            isOpen: false,
            isSpecialSession: false,
            statusType: 'PRE_MARKET',
            holidayName: null,
            sessionName: null,
            displayMessage: `Closed (Opens ${openTimeStr})`,
        };
    }

    return {
        country,
        exchange: config.exchange,
        isOpen: false,
        isSpecialSession: false,
        statusType: 'AFTER_HOURS',
        holidayName: null,
        sessionName: null,
        displayMessage: `Closed (Opens ${openTimeStr})`,
    };
};

export const getExpectedIntradayDateKey = (
    now: Date,
    country: MarketCountry
): string => {
    const config = MARKET_CONFIGS[country];
    const { dateKey } = getMarketParts(now, config.timeZone);
    return dateKey;
};

export const getCalendarDayRange = (startDateKey: string, endDateKey: string): string[] => {
    const parseUtcMs = (key: string): number => {
        const parts = key.split('-').map(Number);
        if (parts.length !== 3) return NaN;
        return Date.UTC(parts[0], parts[1] - 1, parts[2]);
    };
    const startMs = parseUtcMs(startDateKey);
    const endMs = parseUtcMs(endDateKey);
    if (isNaN(startMs) || isNaN(endMs) || startMs > endMs) {
        return [];
    }
    const days: string[] = [];
    const oneDayMs = 24 * 60 * 60 * 1000;
    for (let ms = startMs; ms <= endMs; ms += oneDayMs) {
        const dt = new Date(ms);
        const y = dt.getUTCFullYear();
        const m = String(dt.getUTCMonth() + 1).padStart(2, '0');
        const d = String(dt.getUTCDate()).padStart(2, '0');
        days.push(`${y}-${m}-${d}`);
    }
    return days;
};

export interface NonTradingDayReason {
    type: 'WEEKEND' | 'HOLIDAY';
    label: string;
}

export const getDayNonTradingReason = (
    dateKey: string,
    country: MarketCountry,
    holidays: MarketHoliday[],
    specialSessions: SpecialTradingSession[] = []
): NonTradingDayReason | null => {
    const hasSpecialSession = specialSessions.some(
        (s) => s.country === country && s.sessionDate === dateKey
    );
    if (hasSpecialSession) {
        return null;
    }

    const holidayMatch = holidays.find(
        (h) => h.country === country && h.holidayDate === dateKey
    );
    if (holidayMatch) {
        return {
            type: 'HOLIDAY',
            label: holidayMatch.name,
        };
    }

    const parts = dateKey.split('-').map(Number);
    if (parts.length === 3) {
        const utcDay = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2])).getUTCDay();
        if (utcDay === 0 || utcDay === 6) {
            return {
                type: 'WEEKEND',
                label: utcDay === 6 ? 'Saturday' : 'Sunday',
            };
        }
    }

    return null;
};
