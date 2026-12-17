import React, { useMemo, useState } from 'react';
import { ChevronDown, ChevronRight } from 'lucide-react';
import type { Ticker, TickerType } from '../services/api';

interface SidebarProps {
    tickers: Ticker[];
    selectedTicker: string | null;
    onSelectTicker: (symbol: string) => void;
}

interface SectionGroup {
    key: TickerType;
    header: string;
    items: Ticker[];
}

const Sidebar: React.FC<SidebarProps> = ({ tickers, selectedTicker, onSelectTicker }) => {
    const [collapsedSections, setCollapsedSections] = useState<Record<string, boolean>>({});

    const toggleSection = (key: TickerType) => {
        setCollapsedSections((prev) => ({
            ...prev,
            [key]: !prev[key],
        }));
    };

    const sections: SectionGroup[] = useMemo(() => {
        const groups = new Map<TickerType, Ticker[]>();

        for (const ticker of tickers) {
            const type: TickerType = ticker.type || 'STOCK';
            const list = groups.get(type) ?? [];
            list.push(ticker);
            groups.set(type, list);
        }

        const order: TickerType[] = ['INDEX', 'STOCK'];
        return order
            .filter((type) => groups.has(type))
            .map((type) => ({
                key: type,
                header: type === 'INDEX' ? 'IN - INDEX' : 'IN - STOCK',
                items: [...(groups.get(type) ?? [])].sort((a, b) =>
                    a.symbol.localeCompare(b.symbol)
                ),
            }));
    }, [tickers]);

    return (
        <div className="w-64 bg-slate-800 text-slate-300 flex flex-col h-full border-r border-slate-700 select-none">
            <div className="p-4 border-b border-slate-700">
                <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-500">
                    Tickers
                </h2>
            </div>
            <div className="flex-1 overflow-y-auto py-2">
                {tickers.length === 0 ? (
                    <div className="px-5 py-2 text-xs text-slate-500 italic">None available</div>
                ) : (
                    sections.map((section) => {
                        const isCollapsed = Boolean(collapsedSections[section.key]);
                        return (
                            <div key={section.key} className="mb-2">
                                <button
                                    type="button"
                                    onClick={() => toggleSection(section.key)}
                                    className="w-full px-4 py-1.5 flex items-center justify-between text-xs font-semibold uppercase tracking-wider text-slate-400 hover:text-slate-200 transition-colors"
                                >
                                    <span>
                                        {section.header} ({section.items.length})
                                    </span>
                                    {isCollapsed ? (
                                        <ChevronRight size={14} />
                                    ) : (
                                        <ChevronDown size={14} />
                                    )}
                                </button>
                                {!isCollapsed && (
                                    <ul>
                                        {section.items.map((ticker) => (
                                            <li key={ticker.symbol}>
                                                <button
                                                    type="button"
                                                    onClick={() => onSelectTicker(ticker.symbol)}
                                                    className={`w-full text-left px-4 py-2 hover:bg-slate-700 transition-colors flex flex-col ${
                                                        selectedTicker === ticker.symbol
                                                            ? 'bg-slate-700 text-white border-l-4 border-blue-500'
                                                            : 'pl-5'
                                                    }`}
                                                >
                                                    <span className="font-medium text-sm">
                                                        {ticker.symbol}
                                                    </span>
                                                    <span className="text-[10px] text-slate-500 truncate w-full">
                                                        {ticker.name}
                                                    </span>
                                                </button>
                                            </li>
                                        ))}
                                    </ul>
                                )}
                            </div>
                        );
                    })
                )}
            </div>
        </div>
    );
};

export default Sidebar;
