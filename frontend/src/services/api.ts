import axios from 'axios';

const API_BASE_URL = `${import.meta.env.NEXT_PUBLIC_API_URL || ''}/api`;

export const CHART_WINDOW = 250;

const INTRADAY_CACHE_DURATION = 30 * 1000; // 30 seconds for live page 0
const HISTORICAL_CACHE_DURATION = 60 * 60 * 1000; // 1 hour for historical pages & configs
const MAX_CACHE_ENTRIES = 50;

interface CacheEntry<T> {
  data: T;
  timestamp: number;
  ttlMs: number;
}

class BoundedLruCache<T> {
  private readonly store = new Map<string, CacheEntry<T>>();
  private readonly maxEntries: number;
  private readonly defaultTtlMs: number;

  constructor(maxEntries = MAX_CACHE_ENTRIES, defaultTtlMs = INTRADAY_CACHE_DURATION) {
    this.maxEntries = maxEntries;
    this.defaultTtlMs = defaultTtlMs;
  }

  get(key: string): T | undefined {
    const entry = this.store.get(key);
    if (!entry) return undefined;

    if (Date.now() - entry.timestamp >= entry.ttlMs) {
      this.store.delete(key);
      return undefined;
    }

    // Refresh LRU recency
    this.store.delete(key);
    this.store.set(key, entry);
    return entry.data;
  }

  set(key: string, data: T, ttlMs = this.defaultTtlMs): void {
    this.store.delete(key);
    this.store.set(key, {
      data,
      timestamp: Date.now(),
      ttlMs,
    });

    while (this.store.size > this.maxEntries) {
      const oldestKey = this.store.keys().next().value;
      if (oldestKey === undefined) break;
      this.store.delete(oldestKey);
    }
  }

  deleteByPrefix(prefix: string): void {
    for (const key of Array.from(this.store.keys())) {
      if (key.startsWith(prefix)) {
        this.store.delete(key);
      }
    }
  }

  clear(): void {
    this.store.clear();
  }
}

export type TickerType = 'STOCK' | 'INDEX';

export interface Ticker {
  id: number;
  symbol: string;
  name: string;
  type?: TickerType;
}

export interface DailyCandleData {
  date: string;
  open: number;
  high: number;
  low: number;
  close: number;
  vol: number;
}

export type Timeframe = '15M';

export interface IndicatorConfig {
  timeframe: string;
  type: string;
  source: string;
  params: string;
  label: string;
}

export interface IndicatorPoint {
  date: string;
  values: Record<string, number>;
}

export interface IndicatorSeries {
  type: string;
  source: string;
  params: string;
  label: string;
  points: IndicatorPoint[];
}

export const indicatorKey = (
  item: Pick<IndicatorConfig | IndicatorSeries, 'type' | 'source' | 'params'>
): string => `${item.type}|${item.source}|${item.params}`;

const candleDataCache = new BoundedLruCache<DailyCandleData[]>(
  MAX_CACHE_ENTRIES,
  INTRADAY_CACHE_DURATION
);
const indicatorCache = new BoundedLruCache<IndicatorSeries[]>(
  MAX_CACHE_ENTRIES,
  INTRADAY_CACHE_DURATION
);
const indicatorConfigCache = new BoundedLruCache<IndicatorConfig[]>(
  1,
  HISTORICAL_CACHE_DURATION
);

export const invalidateTickerCaches = (symbol: string): void => {
  const prefix = `${symbol}:`;
  candleDataCache.deleteByPrefix(prefix);
  indicatorCache.deleteByPrefix(prefix);
};

export const clearApiCaches = (): void => {
  candleDataCache.clear();
  indicatorCache.clear();
  indicatorConfigCache.clear();
};

export const getTickers = async (): Promise<Ticker[]> => {
  const response = await axios.get(`${API_BASE_URL}/tickers`);
  return response.data;
};

export const getCandleData = async (
  symbol: string,
  timeframe: Timeframe = '15M',
  page: number = 0,
  size: number = CHART_WINDOW,
  forceFresh = false,
  endDate?: string
): Promise<DailyCandleData[]> => {
  const cacheKey = `${symbol}:${timeframe}:${page}:${size ?? 'default'}:${endDate ?? 'latest'}`;
  if (!forceFresh) {
    const cached = candleDataCache.get(cacheKey);
    if (cached !== undefined) return cached;
  }

  const url = `${API_BASE_URL}/tickers/${symbol}/candle`;
  const params: Record<string, string | number> = {
    timeframe: timeframe.toLowerCase(),
    page,
    size,
  };
  if (endDate) {
    params.endDate = endDate;
  }

  const response = await axios.get<DailyCandleData[]>(url, { params });
  const ttl = page > 0 ? HISTORICAL_CACHE_DURATION : INTRADAY_CACHE_DURATION;
  candleDataCache.set(cacheKey, response.data, ttl);
  return response.data;
};

export const getIndicatorConfigs = async (): Promise<IndicatorConfig[]> => {
  const cacheKey = 'indicator-definitions';
  const cached = indicatorConfigCache.get(cacheKey);
  if (cached !== undefined) return cached;

  const response = await axios.get<IndicatorConfig[]>(`${API_BASE_URL}/indicator-definitions`);
  indicatorConfigCache.set(cacheKey, response.data, HISTORICAL_CACHE_DURATION);
  return response.data;
};

export const getIndicatorSeries = async (
  symbol: string,
  timeframe: Timeframe = '15M',
  page: number = 0,
  size: number = CHART_WINDOW,
  forceFresh = false,
  endDate?: string
): Promise<IndicatorSeries[]> => {
  const cacheKey = `${symbol}:${timeframe}:${page}:${size ?? 'default'}:${endDate ?? 'latest'}`;
  if (!forceFresh) {
    const cached = indicatorCache.get(cacheKey);
    if (cached !== undefined) return cached;
  }

  const url = `${API_BASE_URL}/tickers/${symbol}/indicators`;
  const params: Record<string, string | number> = {
    timeframe: timeframe.toLowerCase(),
    page,
    size,
  };
  if (endDate) {
    params.endDate = endDate;
  }

  const response = await axios.get<IndicatorSeries[]>(url, { params });
  const ttl = page > 0 ? HISTORICAL_CACHE_DURATION : INTRADAY_CACHE_DURATION;
  indicatorCache.set(cacheKey, response.data, ttl);
  return response.data;
};

export interface MarketHoliday {
  id: number;
  country: 'IN' | 'US';
  holidayDate: string;
  name: string;
}

export const STORAGE_KEY_MARKET_HOLIDAYS = 'alphaflow_market_holidays';
export const STORAGE_KEY_SPECIAL_SESSIONS = 'alphaflow_special_sessions';
export const MARKET_HOLIDAYS_TTL_MS = 24 * 60 * 60 * 1000;

export interface SpecialTradingSession {
  id: number;
  country: 'IN';
  sessionDate: string;
  sessionName: string;
  sessionStartTime: string;
  sessionEndTime: string;
}

export interface CachedSpecialSessions {
  timestamp: number;
  expiresAt: number;
  sessions: SpecialTradingSession[];
}

export interface CachedMarketHolidays {
  timestamp: number;
  expiresAt: number;
  holidays: MarketHoliday[];
}

export const getMarketHolidays = async (): Promise<MarketHoliday[]> => {
  const url = `${API_BASE_URL}/markets/holidays`;
  const response = await axios.get(url);
  return response.data;
};

let inFlightHolidaysPromise: Promise<MarketHoliday[]> | null = null;

export const getCachedMarketHolidays = async (): Promise<MarketHoliday[]> => {
  if (typeof window !== 'undefined') {
    try {
      const raw = localStorage.getItem(STORAGE_KEY_MARKET_HOLIDAYS);
      if (raw) {
        const parsed: CachedMarketHolidays = JSON.parse(raw);
        if (
          parsed &&
          typeof parsed.expiresAt === 'number' &&
          Date.now() < parsed.expiresAt &&
          Array.isArray(parsed.holidays) &&
          parsed.holidays.length > 0
        ) {
          return parsed.holidays;
        }
      }
    } catch (error) {
      console.warn('Failed to read market holidays from localStorage:', error);
    }
  }

  if (!inFlightHolidaysPromise) {
    inFlightHolidaysPromise = getMarketHolidays()
      .then((holidays) => {
        if (typeof window !== 'undefined' && Array.isArray(holidays) && holidays.length > 0) {
          try {
            const now = Date.now();
            const payload: CachedMarketHolidays = {
              timestamp: now,
              expiresAt: now + MARKET_HOLIDAYS_TTL_MS,
              holidays,
            };
            localStorage.setItem(STORAGE_KEY_MARKET_HOLIDAYS, JSON.stringify(payload));
          } catch (error) {
            console.warn('Failed to cache market holidays in localStorage:', error);
          }
        }
        return holidays;
      })
      .finally(() => {
        inFlightHolidaysPromise = null;
      });
  }

  return inFlightHolidaysPromise;
};

export const getSpecialTradingSessions = async (): Promise<SpecialTradingSession[]> => {
  const url = `${API_BASE_URL}/markets/special-sessions`;
  const response = await axios.get(url);
  return response.data;
};

let inFlightSpecialSessionsPromise: Promise<SpecialTradingSession[]> | null = null;

export const getCachedSpecialSessions = async (): Promise<SpecialTradingSession[]> => {
  if (typeof window !== 'undefined') {
    try {
      const raw = localStorage.getItem(STORAGE_KEY_SPECIAL_SESSIONS);
      if (raw) {
        const parsed: CachedSpecialSessions = JSON.parse(raw);
        if (
          parsed &&
          typeof parsed.expiresAt === 'number' &&
          Date.now() < parsed.expiresAt &&
          Array.isArray(parsed.sessions) &&
          parsed.sessions.length > 0
        ) {
          return parsed.sessions;
        }
      }
    } catch (error) {
      console.warn('Failed to read special sessions from localStorage:', error);
    }
  }

  if (!inFlightSpecialSessionsPromise) {
    inFlightSpecialSessionsPromise = getSpecialTradingSessions()
      .then((sessions) => {
        if (typeof window !== 'undefined' && Array.isArray(sessions) && sessions.length > 0) {
          try {
            const now = Date.now();
            const payload: CachedSpecialSessions = {
              timestamp: now,
              expiresAt: now + MARKET_HOLIDAYS_TTL_MS,
              sessions,
            };
            localStorage.setItem(STORAGE_KEY_SPECIAL_SESSIONS, JSON.stringify(payload));
          } catch (error) {
            console.warn('Failed to cache special sessions in localStorage:', error);
          }
        }
        return sessions;
      })
      .finally(() => {
        inFlightSpecialSessionsPromise = null;
      });
  }

  return inFlightSpecialSessionsPromise;
};

export type StrategyExecutionMode = 'LIVE_ONLY' | 'BACKTEST_ONLY' | 'BOTH' | 'NONE';

export interface StrategySummary {
  name: string;
  tickerScope: string;
  executionMode: StrategyExecutionMode;
  backtestEligible: boolean;
  runCount: number;
  latestEntryDate: string | null;
  latestFinalAmount: number | null;
  cagrPct: number | null;
}

export interface StrategyRun {
  id: number;
  strategyName: string;
  tickerSymbol: string;
  entryDate: string;
  exitDate: string | null;
  direction: string;
  entryPrice: number;
  exitPrice: number | null;
  investedAmount: number | null;
  finalAmount: number | null;
  notification: boolean;
  state: Record<string, unknown>;
}

export interface StrategyRunPage {
  content: StrategyRun[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export const getStrategies = async (ticker: string): Promise<StrategySummary[]> => {
  const url = `${API_BASE_URL}/strategies`;
  const response = await axios.get(url, { params: { ticker } });
  return response.data;
};

export const getStrategyRuns = async (
  strategyName: string,
  ticker: string,
  page: number,
  size: number
): Promise<StrategyRunPage> => {
  const url = `${API_BASE_URL}/strategies/${encodeURIComponent(strategyName)}/runs`;
  const response = await axios.get(url, { params: { ticker, page, size } });
  return response.data;
};
