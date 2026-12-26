import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Activity, AlertCircle, Bell, ChevronLeft, ChevronRight, Loader2 } from 'lucide-react';
import {
  getStrategies,
  getStrategyRuns,
  type StrategyRun,
  type StrategySummary,
} from '../services/api';

interface StrategiesViewProps {
  selectedTicker: string | null;
}

const RUNS_PAGE_SIZE = 25;

const formatStateValue = (value: unknown): string => {
  if (value === null || value === undefined) {
    return '—';
  }
  if (Array.isArray(value)) {
    return value.length > 0 ? value.map((item) => String(item)).join(', ') : '[]';
  }
  if (typeof value === 'object') {
    return JSON.stringify(value);
  }
  return String(value);
};

const formatCurrency = (amount: number): string =>
  `₹${amount.toLocaleString('en-IN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;

const formatReturnPct = (pct: number): string => `${pct >= 0 ? '+' : ''}${pct.toFixed(2)}%`;

type ExitTypeInfo = {
  label: string;
  badgeClass: string;
  priceClass: string;
};

const getExitTypeInfo = (run: StrategyRun): ExitTypeInfo => {
  if (run.exitDate === null) {
    return {
      label: 'Open',
      badgeClass: 'bg-amber-950/60 border-amber-500/40 text-amber-300',
      priceClass: 'text-slate-400',
    };
  }
  const exitType = typeof run.state?.exitType === 'string' ? run.state.exitType : '';
  const exitSignal = typeof run.state?.exitSignal === 'string' ? run.state.exitSignal : '';
  if (exitType === 'SL' || exitSignal.endsWith('_SL')) {
    return {
      label: 'SL',
      badgeClass: 'bg-rose-950/60 border-rose-500/40 text-rose-300',
      priceClass: 'text-rose-300',
    };
  }
  if (exitType === 'TP' || exitSignal.endsWith('_TP')) {
    return {
      label: 'TP',
      badgeClass: 'bg-emerald-950/60 border-emerald-500/40 text-emerald-300',
      priceClass: 'text-emerald-300',
    };
  }
  return {
    label: 'Regular',
    badgeClass: 'bg-sky-950/60 border-sky-500/40 text-sky-300',
    priceClass: 'text-slate-300',
  };
};

const StrategiesView: React.FC<StrategiesViewProps> = ({ selectedTicker }) => {
  const [strategies, setStrategies] = useState<StrategySummary[]>([]);
  const [selectedStrategy, setSelectedStrategy] = useState<{ ticker: string; name: string } | null>(
    null
  );
  const [loadingStrategies, setLoadingStrategies] = useState(false);
  const [strategiesError, setStrategiesError] = useState<string | null>(null);

  const [runs, setRuns] = useState<StrategyRun[]>([]);
  const [selectedRun, setSelectedRun] = useState<StrategyRun | null>(null);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [loadingRuns, setLoadingRuns] = useState(false);
  const [runsError, setRunsError] = useState<string | null>(null);
  const strategiesRequestIdRef = useRef(0);
  const runsRequestIdRef = useRef(0);

  const loadStrategies = useCallback(async (ticker: string) => {
    const requestId = ++strategiesRequestIdRef.current;
    setLoadingStrategies(true);
    setStrategiesError(null);
    setStrategies([]);
    setSelectedStrategy(null);
    setRuns([]);
    setSelectedRun(null);
    setPage(0);
    setTotalPages(0);
    setTotalElements(0);

    try {
      const data = await getStrategies(ticker);
      if (requestId !== strategiesRequestIdRef.current) {
        return;
      }
      const nonEmptyStrategies = data.filter((strategy) => strategy.runCount > 0);
      setStrategies(nonEmptyStrategies);
      if (nonEmptyStrategies.length > 0) {
        setSelectedStrategy({ ticker, name: nonEmptyStrategies[0].name });
      }
    } catch {
      if (requestId !== strategiesRequestIdRef.current) {
        return;
      }
      setStrategiesError(`Failed to load strategies for ${ticker}.`);
    } finally {
      if (requestId === strategiesRequestIdRef.current) {
        setLoadingStrategies(false);
      }
    }
  }, []);

  useEffect(() => {
    if (!selectedTicker) {
      setStrategies([]);
      setSelectedStrategy(null);
      setRuns([]);
      setSelectedRun(null);
      return;
    }
    void loadStrategies(selectedTicker);
  }, [selectedTicker, loadStrategies]);

  const loadRuns = useCallback(async (strategyName: string, ticker: string, targetPage: number) => {
    const requestId = ++runsRequestIdRef.current;
    setLoadingRuns(true);
    setRunsError(null);
    try {
      const pageData = await getStrategyRuns(strategyName, ticker, targetPage, RUNS_PAGE_SIZE);
      if (requestId !== runsRequestIdRef.current) {
        return;
      }
      setRuns(pageData.content);
      setTotalPages(pageData.totalPages);
      setTotalElements(pageData.totalElements);
      setSelectedRun(pageData.content.length > 0 ? pageData.content[0] : null);
    } catch {
      if (requestId !== runsRequestIdRef.current) {
        return;
      }
      setRuns([]);
      setSelectedRun(null);
      setRunsError(`Failed to load runs for ${strategyName}.`);
    } finally {
      if (requestId === runsRequestIdRef.current) {
        setLoadingRuns(false);
      }
    }
  }, []);

  useEffect(() => {
    if (!selectedTicker || !selectedStrategy || selectedStrategy.ticker !== selectedTicker) {
      return;
    }
    void loadRuns(selectedStrategy.name, selectedTicker, page);
  }, [selectedTicker, selectedStrategy, page, loadRuns]);

  const handleSelectStrategy = (strategyName: string) => {
    if (!selectedTicker || strategyName === selectedStrategy?.name) {
      return;
    }
    setPage(0);
    setSelectedStrategy({ ticker: selectedTicker, name: strategyName });
  };

  if (!selectedTicker) {
    return (
      <div className="flex-1 flex items-center justify-center text-slate-500 italic">
        Select a ticker from the sidebar to view strategy runs
      </div>
    );
  }

  if (loadingStrategies) {
    return (
      <div className="flex-1 flex flex-col items-center justify-center text-slate-400 gap-3">
        <Loader2 className="animate-spin text-blue-500" size={32} />
        <p className="text-sm font-semibold">Loading strategies for {selectedTicker}...</p>
      </div>
    );
  }

  if (strategiesError) {
    return (
      <div className="flex-1 flex flex-col items-center justify-center p-8">
        <div className="bg-rose-950/30 border border-rose-500/30 rounded-xl p-6 max-w-md w-full text-center">
          <AlertCircle className="text-rose-400 mx-auto mb-3" size={36} />
          <p className="text-sm text-rose-200">{strategiesError}</p>
          <button
            type="button"
            onClick={() => void loadStrategies(selectedTicker)}
            className="mt-4 px-4 py-1.5 bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold rounded-md transition-colors"
          >
            Retry
          </button>
        </div>
      </div>
    );
  }

  if (strategies.length === 0) {
    return (
      <div className="flex-1 flex flex-col items-center justify-center p-8 text-center">
        <Activity className="text-slate-600 mb-3" size={40} />
        <h2 className="text-base font-semibold text-slate-300">No Strategy Runs Available</h2>
        <p className="text-sm text-slate-500 mt-1">
          No strategies have recorded runs for {selectedTicker}.
        </p>
      </div>
    );
  }

  const activeStrategy =
    strategies.find((s) => s.name === selectedStrategy?.name) ?? strategies[0];
  const stateEntries = selectedRun ? Object.entries(selectedRun.state ?? {}) : [];

  return (
    <div className="flex-1 flex overflow-hidden">
      <aside
        className="w-56 bg-slate-900 text-slate-300 flex flex-col border-r border-slate-800 select-none overflow-y-auto shrink-0"
        aria-label="Strategies navigation"
      >
        <div className="p-3 border-b border-slate-800">
          <h2 className="text-xs font-bold uppercase tracking-wider text-slate-400">
            Strategies ({strategies.length})
          </h2>
          <p className="text-[11px] text-slate-500 mt-0.5 font-mono">{selectedTicker}</p>
        </div>

        <ul className="py-1">
          {strategies.map((strategy) => {
            const isSelected = strategy.name === activeStrategy.name;
            return (
              <li key={strategy.name}>
                <button
                  type="button"
                  onClick={() => handleSelectStrategy(strategy.name)}
                  className={`w-full text-left px-4 py-3 flex flex-col gap-1 transition-colors border-l-4 ${
                    isSelected
                      ? 'bg-slate-800 text-white border-blue-500'
                      : 'border-transparent hover:bg-slate-800/50 text-slate-300'
                  }`}
                >
                  <span className="text-xs font-bold font-mono truncate">{strategy.name}</span>
                  <div className="flex items-center justify-between text-[11px] text-slate-400">
                    <span>{strategy.runCount} runs</span>
                    {strategy.latestEntryDate && (
                      <span className="font-mono">{strategy.latestEntryDate}</span>
                    )}
                  </div>
                </button>
              </li>
            );
          })}
        </ul>
      </aside>

      <section className="flex-1 flex flex-col overflow-hidden bg-slate-950 p-4 gap-4">
        <div className="flex items-center justify-between flex-wrap gap-2 border-b border-slate-800 pb-3">
          <div>
            <h2 className="text-lg font-bold text-white font-mono">{activeStrategy.name}</h2>
            <p className="text-xs text-slate-400">
              {selectedTicker} · {totalElements} total runs
            </p>
          </div>
          <div className="flex items-center gap-2 text-xs">
            {activeStrategy.latestFinalAmount !== null &&
              activeStrategy.latestReturnPct !== null && (
                <span
                  className={`px-2.5 py-1 rounded-md border font-mono font-semibold ${
                    activeStrategy.latestReturnPct >= 0
                      ? 'bg-emerald-950/60 border-emerald-500/40 text-emerald-300'
                      : 'bg-rose-950/60 border-rose-500/40 text-rose-300'
                  }`}
                >
                  {formatCurrency(activeStrategy.latestFinalAmount)} (CAGR{' '}
                  {formatReturnPct(activeStrategy.latestReturnPct)})
                </span>
              )}
            <span className="px-2.5 py-1 rounded-md bg-slate-900 border border-slate-800 text-slate-300 font-mono">
              Scope: {activeStrategy.tickerScope}
            </span>
            <span className="px-2.5 py-1 rounded-md bg-slate-900 border border-slate-800 text-slate-300 font-mono">
              Replay: {activeStrategy.replayEligible ? 'Yes' : 'No'}
            </span>
          </div>
        </div>

        {loadingRuns ? (
          <div className="flex-1 flex flex-col items-center justify-center text-slate-400 gap-2">
            <Loader2 className="animate-spin text-blue-500" size={28} />
            <p className="text-xs font-semibold">Loading strategy runs...</p>
          </div>
        ) : runsError ? (
          <div className="flex-1 flex flex-col items-center justify-center text-center">
            <p className="text-sm text-rose-300">{runsError}</p>
            <button
              type="button"
              onClick={() => void loadRuns(activeStrategy.name, selectedTicker, page)}
              className="mt-3 px-4 py-1.5 bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold rounded-md transition-colors"
            >
              Retry
            </button>
          </div>
        ) : runs.length === 0 ? (
          <div className="flex-1 flex items-center justify-center text-slate-500 text-sm">
            No runs found for {activeStrategy.name}.
          </div>
        ) : (
          <div className="flex-1 flex flex-col lg:flex-row gap-4 min-h-0 overflow-hidden">
            <div className="flex-1 flex flex-col bg-slate-900/60 border border-slate-800 rounded-lg overflow-hidden min-w-0">
              <div className="overflow-auto flex-1">
                <table className="w-full text-left border-collapse text-xs">
                  <thead className="bg-slate-900 text-slate-400 uppercase tracking-wider sticky top-0 border-b border-slate-800">
                    <tr>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Entry Date</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Exit Date</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Direction</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Exit Type</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Entry Price</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Exit Price</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">Amount</th>
                      <th className="px-3 py-2.5 font-semibold whitespace-nowrap">CAGR %</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/70">
                    {runs.map((run) => {
                      const isRunSelected = selectedRun?.id === run.id;
                      const exitInfo = getExitTypeInfo(run);
                      const returnColorClass =
                        run.returnPct === null
                          ? 'text-slate-400'
                          : run.returnPct >= 0
                            ? 'text-emerald-300'
                            : 'text-rose-300';
                      return (
                        <tr
                          key={run.id}
                          onClick={() => setSelectedRun(run)}
                          className={`cursor-pointer transition-colors ${
                            isRunSelected
                              ? 'bg-blue-600/20 text-white'
                              : 'text-slate-300 hover:bg-slate-800/50'
                          }`}
                        >
                          <td className="px-3 py-2.5 font-mono font-semibold whitespace-nowrap">
                            {run.entryDate}
                          </td>
                          <td className="px-3 py-2.5 font-mono text-slate-300 whitespace-nowrap">
                            {run.exitDate ?? '—'}
                          </td>
                          <td className="px-3 py-2.5 font-mono font-semibold whitespace-nowrap">
                            {run.direction}
                          </td>
                          <td className="px-3 py-2.5 whitespace-nowrap">
                            <span
                              className={`inline-flex items-center px-2 py-0.5 rounded-full border text-[11px] font-mono font-medium ${exitInfo.badgeClass}`}
                            >
                              {exitInfo.label}
                            </span>
                          </td>
                          <td className="px-3 py-2.5 font-mono whitespace-nowrap">
                            {run.entryPrice.toFixed(2)}
                          </td>
                          <td
                            className={`px-3 py-2.5 font-mono whitespace-nowrap ${exitInfo.priceClass}`}
                          >
                            {run.exitPrice !== null ? run.exitPrice.toFixed(2) : '—'}
                          </td>
                          <td className="px-3 py-2.5 font-mono whitespace-nowrap text-slate-200">
                            {run.finalAmount !== null ? formatCurrency(run.finalAmount) : '—'}
                          </td>
                          <td
                            className={`px-3 py-2.5 font-mono font-semibold whitespace-nowrap ${returnColorClass}`}
                          >
                            {run.returnPct !== null ? formatReturnPct(run.returnPct) : '—'}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>

              {totalPages > 1 && (
                <div className="flex items-center justify-between px-3 py-2 border-t border-slate-800 bg-slate-900 text-xs text-slate-300">
                  <button
                    type="button"
                    disabled={page === 0}
                    onClick={() => setPage((prev) => Math.max(0, prev - 1))}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    <ChevronLeft size={14} />
                    Prev
                  </button>
                  <span className="font-mono text-slate-400">
                    Page {page + 1} of {totalPages}
                  </span>
                  <button
                    type="button"
                    disabled={page + 1 >= totalPages}
                    onClick={() => setPage((prev) => prev + 1)}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Next
                    <ChevronRight size={14} />
                  </button>
                </div>
              )}
            </div>

            <div className="lg:w-80 xl:w-96 shrink-0 flex flex-col bg-slate-900/60 border border-slate-800 rounded-lg overflow-hidden">
              <div className="px-4 py-2.5 border-b border-slate-800 bg-slate-900 flex items-center justify-between">
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-300">
                  Run State Details
                </h3>
                {selectedRun && (
                  <span className="text-xs font-mono text-blue-400">
                    {selectedRun.entryDate} → {selectedRun.exitDate ?? 'Open'}
                  </span>
                )}
              </div>

              <div className="overflow-y-auto flex-1">
                {!selectedRun ? (
                  <div className="p-6 text-center text-xs text-slate-500">
                    No state fields recorded for this run.
                  </div>
                ) : (
                  <table className="w-full text-left border-collapse text-xs">
                    <thead className="bg-slate-900/80 text-slate-400 uppercase tracking-wider border-b border-slate-800">
                      <tr>
                        <th className="px-4 py-2 font-semibold w-1/2">Field</th>
                        <th className="px-4 py-2 font-semibold w-1/2">Value</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/70">
                      <tr className="hover:bg-slate-800/30">
                        <td className="px-4 py-2 font-mono text-slate-300">investedAmount</td>
                        <td className="px-4 py-2 font-mono text-white">
                          {selectedRun.investedAmount !== null
                            ? formatCurrency(selectedRun.investedAmount)
                            : '—'}
                        </td>
                      </tr>
                      <tr className="hover:bg-slate-800/30">
                        <td className="px-4 py-2 font-mono text-slate-300">finalAmount</td>
                        <td className="px-4 py-2 font-mono text-white">
                          {selectedRun.finalAmount !== null
                            ? formatCurrency(selectedRun.finalAmount)
                            : '—'}
                        </td>
                      </tr>
                      <tr className="hover:bg-slate-800/30">
                        <td className="px-4 py-2 font-mono text-slate-300">cagrPct</td>
                        <td className="px-4 py-2 font-mono text-white">
                          {selectedRun.returnPct !== null
                            ? formatReturnPct(selectedRun.returnPct)
                            : '—'}
                        </td>
                      </tr>
                      <tr className="hover:bg-slate-800/30">
                        <td className="px-4 py-2 font-mono text-slate-300">notification</td>
                        <td className="px-4 py-2 font-mono text-white">
                          {selectedRun.notification ? (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-950/60 border border-emerald-500/40 text-emerald-300 text-[11px] font-medium">
                              <Bell size={10} />
                              Sent
                            </span>
                          ) : (
                            '—'
                          )}
                        </td>
                      </tr>
                      {stateEntries.map(([key, value]) => (
                        <tr key={key} className="hover:bg-slate-800/30">
                          <td className="px-4 py-2 font-mono text-slate-300">{key}</td>
                          <td className="px-4 py-2 font-mono text-white break-all">
                            {formatStateValue(value)}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>
            </div>
          </div>
        )}
      </section>
    </div>
  );
};

export default StrategiesView;
