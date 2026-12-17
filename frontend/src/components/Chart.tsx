import React, { useEffect, useRef, useState } from 'react';
import type { ISeriesApi, Logical, LogicalRange } from 'lightweight-charts';
import {
    CandlestickSeries,
    ColorType,
    HistogramSeries,
    LineSeries,
    createChart,
} from 'lightweight-charts';
import { INDICATOR_ORDER, SUPERTREND_COLORS } from '../config/indicatorColors';
import { type DailyCandleData, type IndicatorSeries, indicatorKey } from '../services/api';
import { sanitizeAndOrderCandles, sanitizeIndicatorPoints } from '../utils/chartHelpers';

interface LegendEntry {
    label: string;
    color: string;
}

interface ChartProps {
    data: DailyCandleData[];
    indicators?: IndicatorSeries[];
    enabled?: Set<string>;
    symbol: string;
    timeframe: string;
    onLoadOlderData?: () => void;
    showVolume?: boolean;
}

const DEFAULT_VISIBLE_BARS = 250;
const RIGHT_MARGIN_BARS = 10;

const Chart: React.FC<ChartProps> = ({
    data,
    indicators = [],
    enabled = new Set<string>(),
    symbol,
    timeframe,
    onLoadOlderData,
    showVolume = false,
}) => {
    const chartContainerRef = useRef<HTMLDivElement>(null);
    const chartRef = useRef<ReturnType<typeof createChart> | null>(null);
    const visibleLogicalRangeRef = useRef<LogicalRange | null>(null);
    const prevDataLengthRef = useRef<number>(0);
    const prevSymbolTimeframeRef = useRef<string>('');
    const isSettingRangeRef = useRef<boolean>(false);
    const [legend, setLegend] = useState<LegendEntry[]>([]);

    const applyDefaultVisibleRange = (
        chart: ReturnType<typeof createChart>,
        totalBars: number
    ) => {
        if (totalBars <= 0) return;
        isSettingRangeRef.current = true;
        const targetRange: LogicalRange = {
            from: Math.max(0, totalBars - DEFAULT_VISIBLE_BARS) as Logical,
            to: (totalBars - 1 + RIGHT_MARGIN_BARS) as Logical,
        };
        chart.timeScale().setVisibleLogicalRange(targetRange);
        visibleLogicalRangeRef.current = targetRange;
        requestAnimationFrame(() => {
            isSettingRangeRef.current = false;
        });
    };

    useEffect(() => {
        const container = chartContainerRef.current;
        if (!container) return;

        const key = `${symbol}:${timeframe}`;
        if (prevSymbolTimeframeRef.current !== key) {
            prevSymbolTimeframeRef.current = key;
            visibleLogicalRangeRef.current = null;
            prevDataLengthRef.current = 0;
        }

        const sanitizedData = sanitizeAndOrderCandles(data);

        const chart = createChart(container, {
            layout: {
                background: { type: ColorType.Solid, color: '#020617' },
                textColor: '#94a3b8',
            },
            grid: {
                vertLines: { color: '#1e293b' },
                horzLines: { color: '#1e293b' },
            },
            width: container.clientWidth || 800,
            height: container.clientHeight || 500,
            timeScale: {
                timeVisible: true,
                secondsVisible: false,
                borderColor: '#334155',
                rightOffset: RIGHT_MARGIN_BARS,
            },
            rightPriceScale: {
                borderColor: '#334155',
            },
            crosshair: {
                mode: 1,
            },
        });
        chartRef.current = chart;

        const candlestickSeries = chart.addSeries(CandlestickSeries, {
            upColor: '#22c55e',
            downColor: '#ef4444',
            borderVisible: false,
            wickUpColor: '#22c55e',
            wickDownColor: '#ef4444',
        });

        try {
            candlestickSeries.setData(
                sanitizedData.map((bar) => ({
                    time: bar.time,
                    open: bar.open,
                    high: bar.high,
                    low: bar.low,
                    close: bar.close,
                }))
            );
        } catch (err) {
            console.error('Failed to set candlestick data:', err);
        }

        if (showVolume) {
            const volumeSeries = chart.addSeries(HistogramSeries, {
                color: '#3b82f6',
                priceFormat: { type: 'volume' },
                priceScaleId: '',
            });
            volumeSeries.priceScale().applyOptions({ scaleMargins: { top: 0.8, bottom: 0 } });
            try {
                volumeSeries.setData(
                    sanitizedData.map((bar) => ({
                        time: bar.time,
                        value: bar.vol,
                        color:
                            bar.close >= bar.open
                                ? 'rgba(34, 197, 94, 0.45)'
                                : 'rgba(239, 68, 68, 0.45)',
                    }))
                );
            } catch (err) {
                console.error('Failed to set volume series data:', err);
            }
        }

        const sortedIndicators = [...indicators].sort((a, b) => {
            const idxA = INDICATOR_ORDER.indexOf(a.label);
            const idxB = INDICATOR_ORDER.indexOf(b.label);
            if (idxA === -1 && idxB === -1) return a.label.localeCompare(b.label);
            if (idxA === -1) return 1;
            if (idxB === -1) return -1;
            return idxA - idxB;
        });

        const legendEntries: LegendEntry[] = [];
        for (const series of sortedIndicators) {
            const isVolumeSma = series.type === 'SMA' && series.source === 'VOLUME';
            if (isVolumeSma) {
                if (!showVolume) continue;
            } else {
                const seriesKey = indicatorKey(series);
                if (!enabled.has(seriesKey)) continue;
            }

            const points = sanitizeIndicatorPoints(series.points);
            if (points.length === 0) continue;

            const latest = points[points.length - 1];
            const latestColor = isVolumeSma
                ? '#3b82f6'
                : latest.direction >= 0
                  ? SUPERTREND_COLORS.bullish
                  : SUPERTREND_COLORS.bearish;

            const line: ISeriesApi<'Line'> = chart.addSeries(LineSeries, {
                color: latestColor,
                lineWidth: isVolumeSma ? 1 : 2,
                priceLineVisible: false,
                lastValueVisible: true,
                ...(isVolumeSma ? { priceScaleId: '' } : {}),
            });
            if (isVolumeSma) {
                line.priceScale().applyOptions({ scaleMargins: { top: 0.8, bottom: 0 } });
            }

            try {
                line.setData(
                    points.map((point) => ({
                        time: point.time,
                        value: point.value,
                        color: isVolumeSma
                            ? '#3b82f6'
                            : point.direction >= 0
                              ? SUPERTREND_COLORS.bullish
                              : SUPERTREND_COLORS.bearish,
                    }))
                );
            } catch (err) {
                console.error('Failed to set indicator line data:', err);
            }

            legendEntries.push({
                label: `${series.label} - ${latest.value.toFixed(2)}`,
                color: latestColor,
            });
        }

        // Preserve scroll position when older data is prepended
        if (visibleLogicalRangeRef.current && prevDataLengthRef.current > 0) {
            const addedCount = sanitizedData.length - prevDataLengthRef.current;
            if (addedCount > 0) {
                visibleLogicalRangeRef.current = {
                    from: (visibleLogicalRangeRef.current.from + addedCount) as Logical,
                    to: (visibleLogicalRangeRef.current.to + addedCount) as Logical,
                };
            }
        }
        prevDataLengthRef.current = sanitizedData.length;

        if (visibleLogicalRangeRef.current) {
            isSettingRangeRef.current = true;
            chart.timeScale().setVisibleLogicalRange(visibleLogicalRangeRef.current);
            requestAnimationFrame(() => {
                isSettingRangeRef.current = false;
            });
        } else if (sanitizedData.length > 0) {
            applyDefaultVisibleRange(chart, sanitizedData.length);
        }

        setLegend(legendEntries);

        const resizeObserver = new ResizeObserver((entries) => {
            if (!entries || entries.length === 0) return;
            const { width: newWidth, height: newHeight } = entries[0].contentRect;
            if (newWidth > 0 && newHeight > 0) {
                try {
                    chart.applyOptions({ width: newWidth, height: newHeight });
                } catch (err) {
                    console.error('Failed to resize chart:', err);
                }
            }
        });
        resizeObserver.observe(container);

        chart.timeScale().subscribeVisibleLogicalRangeChange((logicalRange) => {
            if (!logicalRange || isSettingRangeRef.current) return;
            visibleLogicalRangeRef.current = logicalRange;
            if (logicalRange.from <= 2 && onLoadOlderData) {
                onLoadOlderData();
            }
        });

        return () => {
            resizeObserver.disconnect();
            chartRef.current = null;
            try {
                chart.remove();
            } catch (err) {
                console.error('Failed to clean up chart:', err);
            }
        };
    }, [data, indicators, enabled, symbol, timeframe, onLoadOlderData, showVolume]);

    const handleResetZoom = () => {
        if (!chartRef.current || data.length === 0) return;
        const sanitized = sanitizeAndOrderCandles(data);
        if (sanitized.length === 0) return;
        requestAnimationFrame(() => {
            if (chartRef.current) {
                applyDefaultVisibleRange(chartRef.current, sanitized.length);
            }
        });
    };

    return (
        <div className="relative w-full h-full">
            <div ref={chartContainerRef} className="w-full h-full" />

            {legend.length > 0 && (
                <div className="absolute top-3 left-3 z-10 flex flex-col gap-1 pointer-events-none bg-slate-950/70 px-2.5 py-1.5 rounded border border-slate-800/80 backdrop-blur-sm">
                    {legend.map((entry) => (
                        <div key={entry.label} className="flex items-center gap-2 text-xs font-mono">
                            <span
                                className="inline-block w-2.5 h-0.5 rounded"
                                style={{ backgroundColor: entry.color }}
                            />
                            <span className="text-slate-200">{entry.label}</span>
                        </div>
                    ))}
                </div>
            )}

            <button
                type="button"
                onClick={handleResetZoom}
                className="absolute top-3 right-20 z-10 px-2.5 py-1 text-xs font-semibold text-slate-300 bg-slate-900/90 hover:bg-slate-800 border border-slate-700 rounded shadow transition-colors"
            >
                Reset Zoom
            </button>
        </div>
    );
};

export default Chart;
