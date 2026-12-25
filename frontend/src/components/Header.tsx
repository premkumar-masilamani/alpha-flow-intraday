import React, { useState, useEffect } from 'react';
import { TrendingUp, Clock, Calendar } from 'lucide-react';
import {
    getCachedMarketHolidays,
    getCachedSpecialSessions,
    type MarketHoliday,
    type SpecialTradingSession,
} from '../services/api';
import { getMarketStatus } from '../utils/marketStatus';

export type AppTab = 'chart' | 'strategies';

interface HeaderProps {
    activeTab?: AppTab;
    onSelectTab?: (tab: AppTab) => void;
}

const Header: React.FC<HeaderProps> = ({ activeTab = 'chart', onSelectTab }) => {
    const [currentTime, setCurrentTime] = useState(new Date());
    const [holidays, setHolidays] = useState<MarketHoliday[]>([]);
    const [specialSessions, setSpecialSessions] = useState<SpecialTradingSession[]>([]);

    useEffect(() => {
        const timer = setInterval(() => setCurrentTime(new Date()), 60_000);
        return () => clearInterval(timer);
    }, []);

    useEffect(() => {
        let isMounted = true;
        getCachedMarketHolidays()
            .then((data) => {
                if (isMounted) {
                    setHolidays(data);
                }
            })
            .catch((error) => {
                console.warn('Failed to load market holidays in header:', error);
            });
        getCachedSpecialSessions()
            .then((data) => {
                if (isMounted) {
                    setSpecialSessions(data);
                }
            })
            .catch((error) => {
                console.warn('Failed to load special trading sessions in header:', error);
            });
        return () => {
            isMounted = false;
        };
    }, []);

    const inStatus = getMarketStatus(currentTime, 'IN', holidays, specialSessions);

    const formattedDate = currentTime.toLocaleDateString(undefined, {
        weekday: 'short',
        day: '2-digit',
        month: 'short',
        year: 'numeric'
    });

    const formattedTime = currentTime.toLocaleTimeString(undefined, {
        hour: '2-digit',
        minute: '2-digit',
        hour12: true
    });

    const badgeClasses = inStatus.isSpecialSession && inStatus.isOpen
        ? 'bg-amber-950/40 border-amber-500/40 text-amber-300'
        : inStatus.isOpen
            ? 'bg-emerald-950/40 border-emerald-500/40 text-emerald-300'
            : 'bg-rose-950/40 border-rose-500/40 text-rose-300';

    const dotClasses = inStatus.isSpecialSession && inStatus.isOpen
        ? 'bg-amber-400 shadow-[0_0_8px_rgba(251,191,36,0.8)] animate-pulse'
        : inStatus.isOpen
            ? 'bg-emerald-400 shadow-[0_0_8px_rgba(52,211,153,0.8)] animate-pulse'
            : 'bg-rose-400 shadow-[0_0_8px_rgba(251,113,133,0.8)]';

    const badgeLabel = inStatus.isSpecialSession && inStatus.isOpen
        ? `Special Session • ${inStatus.sessionName}`
        : inStatus.isOpen
            ? 'Market Open'
            : 'Market Closed';

    return (
        <header className="bg-slate-900 text-white px-4 py-3 shadow-md flex items-center justify-between border-b border-slate-800 gap-3 flex-wrap">
            <div className="flex items-center gap-6">
                <div className="flex items-center gap-2">
                    <TrendingUp className="text-blue-400" />
                    <h1 className="text-xl font-bold tracking-tight" id="app-title">Alpha Flow Intraday</h1>
                </div>

                {onSelectTab && (
                    <nav className="flex items-center gap-1 bg-slate-950/70 p-1 rounded-lg border border-slate-800" role="tablist" aria-label="Dashboard views">
                        <button
                            type="button"
                            role="tab"
                            aria-selected={activeTab === 'chart'}
                            onClick={() => onSelectTab('chart')}
                            className={`px-3 py-1 rounded-md text-xs font-semibold transition-colors ${
                                activeTab === 'chart'
                                    ? 'bg-blue-600 text-white shadow-sm'
                                    : 'text-slate-400 hover:text-white hover:bg-slate-800/60'
                            }`}
                        >
                            Chart
                        </button>
                        <button
                            type="button"
                            role="tab"
                            aria-selected={activeTab === 'strategies'}
                            onClick={() => onSelectTab('strategies')}
                            className={`px-3 py-1 rounded-md text-xs font-semibold transition-colors ${
                                activeTab === 'strategies'
                                    ? 'bg-blue-600 text-white shadow-sm'
                                    : 'text-slate-400 hover:text-white hover:bg-slate-800/60'
                            }`}
                        >
                            Strategies
                        </button>
                    </nav>
                )}
            </div>

            <div className="flex items-center gap-3">
                <div
                    className={`flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-medium border transition-colors ${badgeClasses}`}
                    id="market-status"
                    title={inStatus.holidayName ? `Holiday: ${inStatus.holidayName}` : inStatus.displayMessage}
                >
                    <span className={`w-2 h-2 rounded-full inline-block ${dotClasses}`} />
                    <span>{badgeLabel}</span>
                </div>

                <div className="flex items-center gap-3 bg-slate-950/70 border border-slate-800 px-3 py-1.5 rounded-lg shadow-inner">
                    <div className="flex items-center gap-1.5 text-xs text-slate-400 font-medium">
                        <Calendar size={14} className="text-blue-400" />
                        <span>{formattedDate}</span>
                    </div>
                    <span className="text-slate-700">|</span>
                    <div className="flex items-center gap-1.5 text-xs font-mono font-bold text-slate-200">
                        <Clock size={14} className="text-emerald-400" />
                        <span>{formattedTime}</span>
                    </div>
                </div>
            </div>
        </header>
    );
};

export default Header;
