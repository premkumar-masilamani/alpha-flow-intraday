import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Header, { type AppTab } from "./components/Header";
import Sidebar from "./components/Sidebar";
import StrategiesView from "./components/StrategiesView";
import Chart from "./components/Chart";
import IndicatorControls from "./components/IndicatorControls";
import PriceSummaryBanner from "./components/PriceSummaryBanner";
import ErrorBoundary from "./components/ErrorBoundary";
import { INDICATOR_ORDER } from "./config/indicatorColors";
import {
  CHART_WINDOW,
  type DailyCandleData,
  getCachedMarketHolidays,
  getCachedSpecialSessions,
  getCandleData,
  getIndicatorConfigs,
  getIndicatorSeries,
  getTickers,
  type IndicatorConfig,
  indicatorKey,
  type IndicatorSeries,
  type MarketHoliday,
  type SpecialTradingSession,
  type Ticker,
} from "./services/api";
import { getMarketParts, getMarketStatus, type MarketCountry } from "./utils/marketStatus";
import { AlertCircle, Clock, Loader2 } from "lucide-react";

const pctChange = (change: number, base: number): number => {
  if (!base || !Number.isFinite(base)) return 0;
  return (change / base) * 100;
};

const STORAGE_KEY_TICKER = "alphaflow_selected_ticker";

const getInitialTicker = (): string | null => {
  try {
    if (typeof window !== "undefined") {
      const params = new URLSearchParams(window.location.search);
      const urlTicker = params.get("ticker");
      if (urlTicker) return urlTicker;
      const savedTicker = localStorage.getItem(STORAGE_KEY_TICKER);
      if (savedTicker) return savedTicker;
    }
  } catch {
    // ignore
  }
  return null;
};

const getLocalDateKey = (dateStr: string): string => {
  const d = new Date(dateStr);
  if (isNaN(d.getTime())) return dateStr.split("T")[0] || "";
  return getMarketParts(d, "Asia/Kolkata").dateKey;
};

const formatSectionDate = (dateStr?: string | null): string | null => {
  if (!dateStr || dateStr === "N/A") return null;
  const parts = dateStr.split("T")[0].split("-");
  const d =
    parts.length === 3
      ? new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]))
      : new Date(dateStr);
  if (isNaN(d.getTime())) return dateStr;
  const weekday = d.toLocaleDateString("en-US", { weekday: "short" });
  const month = d.toLocaleDateString("en-US", { month: "short" });
  const day = String(d.getDate()).padStart(2, "0");
  const year = d.getFullYear();
  return `${weekday}, ${month} ${day}, ${year}`;
};

const mergeCandles = (older: DailyCandleData[], current: DailyCandleData[]): DailyCandleData[] => {
  const byDate = new Map<string, DailyCandleData>();
  for (const candle of older) {
    byDate.set(candle.date, candle);
  }
  for (const candle of current) {
    byDate.set(candle.date, candle);
  }
  return Array.from(byDate.values()).sort(
    (a, b) => new Date(a.date).getTime() - new Date(b.date).getTime()
  );
};

const mergeIndicators = (
  older: IndicatorSeries[],
  current: IndicatorSeries[]
): IndicatorSeries[] => {
  if (older.length === 0) return current;
  if (current.length === 0) return older;

  const byKey = new Map<string, IndicatorSeries>();
  for (const series of current) {
    byKey.set(indicatorKey(series), series);
  }

  for (const olderSeries of older) {
    const key = indicatorKey(olderSeries);
    const existing = byKey.get(key);
    if (!existing) {
      byKey.set(key, olderSeries);
    } else {
      const pointsByDate = new Map(olderSeries.points.map((p) => [p.date, p]));
      for (const p of existing.points) {
        pointsByDate.set(p.date, p);
      }
      const mergedPoints = Array.from(pointsByDate.values()).sort(
        (a, b) => new Date(a.date).getTime() - new Date(b.date).getTime()
      );
      byKey.set(key, { ...existing, points: mergedPoints });
    }
  }

  return Array.from(byKey.values());
};

function App() {
  const [tickers, setTickers] = useState<Ticker[]>([]);
  const [selectedTicker, setSelectedTicker] = useState<string | null>(getInitialTicker);
  const [activeTab, setActiveTab] = useState<AppTab>("chart");
  const [sidebarOpen] = useState(true);

  const [chartCandleData, setChartCandleData] = useState<DailyCandleData[]>([]);
  const [loadedSymbol, setLoadedSymbol] = useState<string | null>(null);
  const [indicatorConfigs, setIndicatorConfigs] = useState<IndicatorConfig[]>([]);
  const [chartIndicators, setChartIndicators] = useState<IndicatorSeries[]>([]);
  const [enabledIndicators, setEnabledIndicators] = useState<Set<string>>(new Set());

  const [loading, setLoading] = useState(false);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [showVolume, setShowVolume] = useState(false);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(true);
  const [intradayError, setIntradayError] = useState<string | null>(null);
  const [marketHolidays, setMarketHolidays] = useState<MarketHoliday[]>([]);
  const [specialSessions, setSpecialSessions] = useState<SpecialTradingSession[]>([]);

  const selectedTickerObj = useMemo(
    () => tickers.find((t) => t.symbol === selectedTicker),
    [tickers, selectedTicker]
  );

  const selectedTickerCountry: MarketCountry = "IN";
  const selectedTickerName = selectedTickerObj?.name;

  const tickerCountryRef = useRef<MarketCountry>(selectedTickerCountry);
  const marketHolidaysRef = useRef<MarketHoliday[]>(marketHolidays);
  const specialSessionsRef = useRef<SpecialTradingSession[]>(specialSessions);
  const selectedTickerRef = useRef<string | null>(selectedTicker);
  const loadingOlderRef = useRef(false);

  useEffect(() => {
    tickerCountryRef.current = selectedTickerCountry;
    marketHolidaysRef.current = marketHolidays;
    specialSessionsRef.current = specialSessions;
  }, [selectedTickerCountry, marketHolidays, specialSessions]);

  useEffect(() => {
    selectedTickerRef.current = selectedTicker;
  }, [selectedTicker]);

  useEffect(() => {
    let isMounted = true;
    getCachedMarketHolidays()
      .then((data) => {
        if (isMounted) setMarketHolidays(data);
      })
      .catch((error) => {
        console.warn("Failed to load market holidays:", error);
      });
    getCachedSpecialSessions()
      .then((data) => {
        if (isMounted) setSpecialSessions(data);
      })
      .catch((error) => {
        console.warn("Failed to load special trading sessions:", error);
      });
    return () => {
      isMounted = false;
    };
  }, []);

  useEffect(() => {
    let isMounted = true;
    getIndicatorConfigs()
      .then((configs) => {
        if (!isMounted) return;
        const sorted = [...configs].sort((a, b) => {
          const idxA = INDICATOR_ORDER.indexOf(a.label);
          const idxB = INDICATOR_ORDER.indexOf(b.label);
          if (idxA === -1 && idxB === -1) return a.label.localeCompare(b.label);
          if (idxA === -1) return 1;
          if (idxB === -1) return -1;
          return idxA - idxB;
        });
        setIndicatorConfigs(sorted);
        setEnabledIndicators(new Set(sorted.map(indicatorKey)));
      })
      .catch((error) => {
        console.warn("Failed to load indicator definitions:", error);
      });
    return () => {
      isMounted = false;
    };
  }, []);

  useEffect(() => {
    let isMounted = true;
    getTickers()
      .then((data) => {
        if (!isMounted) return;
        setTickers(data);
        if (!selectedTicker && data.length > 0) {
          const defaultTicker = data.find((t) => t.symbol === "NIFTY50") || data[0];
          setSelectedTicker(defaultTicker.symbol);
        }
      })
      .catch((err) => {
        console.error("Failed to load tickers:", err);
      });
    return () => {
      isMounted = false;
    };
  }, [selectedTicker]);

  useEffect(() => {
    if (selectedTicker) {
      try {
        localStorage.setItem(STORAGE_KEY_TICKER, selectedTicker);
      } catch {
        // ignore
      }
    }
  }, [selectedTicker]);

  useEffect(() => {
    if (!selectedTicker) return;

    let active = true;
    setPage(0);
    setHasMore(true);
    setLoadingOlder(false);
    loadingOlderRef.current = false;
    setChartCandleData([]);
    setChartIndicators([]);
    setLoadedSymbol(null);

    const fetchIntraday = async (isInitial = false) => {
      if (isInitial) {
        setLoading(true);
        setIntradayError(null);
      }
      try {
        const [candles, indicators] = await Promise.all([
          getCandleData(selectedTicker, "15M", 0, CHART_WINDOW, !isInitial),
          getIndicatorSeries(selectedTicker, "15M", 0, CHART_WINDOW, !isInitial).catch(() => []),
        ]);

        if (!active) return;

        if (isInitial) {
          setChartCandleData(candles);
          setChartIndicators(indicators);
          setLoadedSymbol(selectedTicker);
          setHasMore(candles.length >= CHART_WINDOW);
        } else {
          setChartCandleData((prev) => mergeCandles(prev, candles));
          setChartIndicators((prev) => mergeIndicators(prev, indicators));
        }
      } catch (err) {
        if (active && isInitial) {
          console.error("Failed to load intraday data:", err);
          setIntradayError("Failed to load intraday data");
        }
      } finally {
        if (active && isInitial) {
          setLoading(false);
        }
      }
    };

    fetchIntraday(true);

    const intervalTimer = setInterval(() => {
      const status = getMarketStatus(
        new Date(),
        tickerCountryRef.current,
        marketHolidaysRef.current,
        specialSessionsRef.current
      );
      if (status.isOpen) {
        fetchIntraday(false);
      }
    }, 15_000);

    return () => {
      active = false;
      clearInterval(intervalTimer);
    };
  }, [selectedTicker]);

  const handleLoadOlderData = useCallback(async () => {
    if (!selectedTicker || !hasMore || loadingOlderRef.current) return;
    loadingOlderRef.current = true;
    setLoadingOlder(true);
    const targetTicker = selectedTicker;
    const nextPage = page + 1;

    try {
      const [olderCandles, olderIndicators] = await Promise.all([
        getCandleData(targetTicker, "15M", nextPage, CHART_WINDOW),
        getIndicatorSeries(targetTicker, "15M", nextPage, CHART_WINDOW).catch(() => []),
      ]);

      if (selectedTickerRef.current !== targetTicker) return;

      if (olderCandles.length === 0) {
        setHasMore(false);
        return;
      }

      setChartCandleData((prev) => mergeCandles(olderCandles, prev));
      setChartIndicators((prev) => mergeIndicators(olderIndicators, prev));
      setPage(nextPage);
      if (olderCandles.length < CHART_WINDOW) {
        setHasMore(false);
      }
    } catch (err) {
      console.warn("Failed to load older intraday data:", err);
    } finally {
      loadingOlderRef.current = false;
      setLoadingOlder(false);
    }
  }, [selectedTicker, hasMore, page]);

  const handleToggleIndicator = useCallback((key: string) => {
    setEnabledIndicators((prev) => {
      const next = new Set(prev);
      if (next.has(key)) {
        next.delete(key);
      } else {
        next.add(key);
      }
      return next;
    });
  }, []);

  const { ltp, openPrice, highPrice, lowPrice, closePrice, totalDayVolume, prevDayClose, chartDateFormatted } =
    useMemo(() => {
      if (chartCandleData.length === 0) {
        return {
          ltp: null,
          openPrice: null,
          highPrice: null,
          lowPrice: null,
          closePrice: null,
          totalDayVolume: null,
          prevDayClose: null,
          chartDateFormatted: null,
        };
      }
      const latest = chartCandleData[chartCandleData.length - 1];
      const latestDayKey = getLocalDateKey(latest.date);
      const sessionCandles = chartCandleData.filter((c) => getLocalDateKey(c.date) === latestDayKey);
      const priorCandles = chartCandleData.filter((c) => getLocalDateKey(c.date) < latestDayKey);

      let priorClose: number | null = null;
      if (priorCandles.length > 0) {
        priorClose = Number(priorCandles[priorCandles.length - 1].close);
      }

      return {
        ltp: Number(latest.close),
        openPrice: Number(sessionCandles[0].open),
        highPrice: Math.max(...sessionCandles.map((c) => Number(c.high))),
        lowPrice: Math.min(...sessionCandles.map((c) => Number(c.low))),
        closePrice: Number(latest.close),
        totalDayVolume: sessionCandles.reduce((acc, c) => acc + (Number(c.vol) || 0), 0),
        prevDayClose: priorClose,
        chartDateFormatted: formatSectionDate(latest.date),
      };
    }, [chartCandleData]);

  const changeBase = prevDayClose ?? openPrice;
  const hasValidChange = closePrice !== null && changeBase !== null && changeBase > 0;
  const change = hasValidChange ? closePrice - changeBase : 0;
  const pct = hasValidChange ? pctChange(change, changeBase) : 0;

  return (
    <div className="flex flex-col h-screen bg-slate-900 overflow-hidden">
      <Header activeTab={activeTab} onSelectTab={setActiveTab} />
      <div className="flex flex-1 overflow-hidden">
        {sidebarOpen && (
          <Sidebar
            tickers={tickers}
            selectedTicker={selectedTicker}
            onSelectTicker={setSelectedTicker}
          />
        )}
        <main className="flex-1 flex flex-col bg-slate-950 overflow-hidden">
          {activeTab === "strategies" ? (
            <StrategiesView selectedTicker={selectedTicker} />
          ) : !selectedTicker ? (
            <div className="flex-1 flex items-center justify-center text-slate-500 italic">
              Select a ticker to view intraday charts
            </div>
          ) : loading && chartCandleData.length === 0 ? (
            <div className="flex-1 flex flex-col items-center justify-center text-slate-500 gap-3">
              <Loader2 className="animate-spin text-blue-500" size={32} />
              <p className="text-sm font-semibold text-slate-400">
                Loading intraday 15-minute data...
              </p>
            </div>
          ) : (
            <div className="flex-1 flex flex-col gap-3 p-4 overflow-hidden">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="text-lg font-bold text-white font-mono">{selectedTicker}</span>
                  {selectedTickerName && (
                    <span className="text-sm text-slate-400 font-medium">
                      ({selectedTickerName})
                    </span>
                  )}
                </div>
                <div className="flex items-center gap-2">
                  {loadingOlder && (
                    <span className="flex items-center gap-1.5 text-xs text-slate-400 font-mono">
                      <Loader2 size={12} className="animate-spin text-blue-400" />
                      Loading older bars...
                    </span>
                  )}
                  <div className="flex items-center gap-1.5 px-3 py-1 bg-slate-900 border border-slate-700 rounded-lg text-xs font-semibold text-blue-400 font-mono shadow-sm">
                    <Clock size={13} className="text-blue-400" />
                    <span>15M Timeframe</span>
                  </div>
                </div>
              </div>

              <PriceSummaryBanner
                ltp={ltp}
                change={hasValidChange ? change : null}
                changePct={hasValidChange ? pct : null}
                changeSubtitle="(vs last day close)"
                open={openPrice}
                high={highPrice}
                low={lowPrice}
                close={closePrice}
                volume={totalDayVolume}
                date={chartDateFormatted}
              />

              <IndicatorControls
                configs={indicatorConfigs.filter(
                  (c) => !(c.type === "SMA" && c.source === "VOLUME")
                )}
                enabled={enabledIndicators}
                onToggle={handleToggleIndicator}
              >
                <button
                  type="button"
                  onClick={() => setShowVolume((prev) => !prev)}
                  aria-pressed={showVolume}
                  className={`px-2.5 py-1 text-xs font-semibold rounded-md border transition-colors ${
                    showVolume
                      ? "bg-blue-600 border-blue-500 text-white"
                      : "bg-slate-900 border-slate-700 text-slate-400 hover:text-slate-200 hover:border-slate-600"
                  }`}
                >
                  Volume
                </button>
              </IndicatorControls>

              <div className="flex-1 relative min-h-0 bg-slate-950 border border-slate-800 rounded-lg overflow-hidden">
                {chartCandleData.length > 0 && loadedSymbol === selectedTicker ? (
                  <ErrorBoundary fallbackTitle="Chart Rendering Error">
                    <Chart
                      data={chartCandleData}
                      indicators={chartIndicators}
                      enabled={enabledIndicators}
                      symbol={loadedSymbol}
                      timeframe="15M"
                      onLoadOlderData={handleLoadOlderData}
                      showVolume={showVolume}
                    />
                  </ErrorBoundary>
                ) : (
                  <div className="absolute inset-0 flex flex-col items-center justify-center text-slate-500 gap-3 p-8">
                    <div className="bg-amber-900/20 border border-amber-500/30 rounded-xl p-6 max-w-md w-full text-center">
                      <AlertCircle className="text-amber-500 mx-auto mb-4" size={48} />
                      <h3 className="text-lg font-bold text-white">
                        {intradayError
                          ? "Failed to Load Intraday Data"
                          : "Intraday Data Unavailable"}
                      </h3>
                      <p className="text-amber-200/70 mt-2 text-sm leading-relaxed">
                        {intradayError
                          ? `Failed to load 15-minute intraday data for ${selectedTicker}.`
                          : `Intraday data is not available for ${selectedTicker}.`}
                      </p>
                    </div>
                  </div>
                )}
              </div>
            </div>
          )}
        </main>
      </div>
    </div>
  );
}

export default App;
