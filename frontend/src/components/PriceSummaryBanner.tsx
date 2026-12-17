import React from 'react';
import { TrendingUp, TrendingDown } from 'lucide-react';

export interface PriceSummaryBannerProps {
  ltp: number | null;
  change?: number | null;
  changePct?: number | null;
  changeSubtitle?: string;
  open: number | null;
  high: number | null;
  low: number | null;
  close: number | null;
  volume?: number | null;
  date?: string | null;
}

export const PriceSummaryBanner: React.FC<PriceSummaryBannerProps> = ({
  ltp,
  change = null,
  changePct = null,
  changeSubtitle,
  open,
  high,
  low,
  close,
  volume,
  date,
}) => {
  const hasValidChange =
    change !== null &&
    change !== undefined &&
    changePct !== null &&
    changePct !== undefined &&
    !isNaN(change) &&
    !isNaN(changePct);

  const isPositive = (change ?? 0) >= 0;

  return (
    <div className="bg-slate-900/60 border border-slate-800 rounded-lg p-4 shadow-lg backdrop-blur flex flex-wrap items-center justify-between gap-4">
      <div className="flex items-center gap-6">
        <div>
          <div className="text-xs font-semibold text-slate-400 uppercase tracking-wider">
            Last Traded Price
          </div>
          <div className="text-2xl font-bold font-mono text-white mt-0.5">
            {ltp !== null && ltp !== undefined
              ? Number(ltp).toLocaleString(undefined, {
                  minimumFractionDigits: 2,
                  maximumFractionDigits: 2,
                })
              : '—'}
          </div>
        </div>
        <div>
          <div className="text-xs font-semibold text-slate-400 uppercase tracking-wider">
            Change{' '}
            {changeSubtitle && (
              <span className="text-[10px] text-slate-500 font-normal lowercase">
                {changeSubtitle}
              </span>
            )}
          </div>
          {hasValidChange ? (
            <div
              className={`text-base font-bold font-mono flex items-center gap-1 mt-0.5 ${
                isPositive ? 'text-emerald-400' : 'text-rose-400'
              }`}
            >
              {isPositive ? <TrendingUp size={16} /> : <TrendingDown size={16} />}
              <span>
                {isPositive ? '+' : ''}
                {change!.toFixed(2)} ({isPositive ? '+' : ''}
                {changePct!.toFixed(2)}%)
              </span>
            </div>
          ) : (
            <div className="text-base font-bold font-mono text-slate-400 mt-0.5">—</div>
          )}
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-4 text-xs font-mono">
        <div className="bg-slate-800/80 px-3 py-1.5 rounded border border-slate-700">
          <span className="text-slate-400 mr-1.5">Open:</span>
          <span className="text-slate-200 font-semibold">
            {open !== null && open !== undefined ? Number(open).toFixed(2) : '—'}
          </span>
        </div>
        <div className="bg-slate-800/80 px-3 py-1.5 rounded border border-slate-700">
          <span className="text-slate-400 mr-1.5">High:</span>
          <span className="text-slate-200 font-semibold">
            {high !== null && high !== undefined ? Number(high).toFixed(2) : '—'}
          </span>
        </div>
        <div className="bg-slate-800/80 px-3 py-1.5 rounded border border-slate-700">
          <span className="text-slate-400 mr-1.5">Low:</span>
          <span className="text-slate-200 font-semibold">
            {low !== null && low !== undefined ? Number(low).toFixed(2) : '—'}
          </span>
        </div>
        <div className="bg-slate-800/80 px-3 py-1.5 rounded border border-slate-700">
          <span className="text-slate-400 mr-1.5">Close:</span>
          <span className="text-slate-200 font-semibold">
            {close !== null && close !== undefined ? Number(close).toFixed(2) : '—'}
          </span>
        </div>
        {volume !== undefined && (
          <div className="bg-slate-800/80 px-3 py-1.5 rounded border border-slate-700">
            <span className="text-slate-400 mr-1.5">Vol:</span>
            <span className="text-slate-200 font-semibold">
              {volume !== null ? Number(volume).toLocaleString() : '—'}
            </span>
          </div>
        )}
        {date && (
          <div className="text-slate-400 font-mono text-xs bg-slate-800/60 px-3 py-1.5 rounded border border-slate-700/80 uppercase">
            {date}
          </div>
        )}
      </div>
    </div>
  );
};

export default PriceSummaryBanner;
