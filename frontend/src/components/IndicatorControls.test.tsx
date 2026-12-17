import { render, screen, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import IndicatorControls from './IndicatorControls';
import { indicatorKey, type IndicatorConfig } from '../services/api';

describe('IndicatorControls Component', () => {
    const configs: IndicatorConfig[] = [
        {
            timeframe: '15M',
            type: 'SUPERTREND',
            source: 'CLOSE',
            params: 'multiplier=3,period=7',
            label: 'SuperTrend (7, 3)',
        },
        {
            timeframe: '15M',
            type: 'SUPERTREND',
            source: 'CLOSE',
            params: 'multiplier=1,period=21',
            label: 'SuperTrend (21, 1)',
        },
        {
            timeframe: '15M',
            type: 'SUPERTREND',
            source: 'CLOSE',
            params: 'multiplier=2,period=14',
            label: 'SuperTrend (14, 2)',
        },
    ];

    it('renders all indicator toggle pills and triggers onToggle', () => {
        const onToggle = vi.fn();
        const enabled = new Set([indicatorKey(configs[0]), indicatorKey(configs[2])]);

        render(<IndicatorControls configs={configs} enabled={enabled} onToggle={onToggle} />);

        const btn73 = screen.getByRole('button', { name: 'SuperTrend (7, 3)' });
        const btn211 = screen.getByRole('button', { name: 'SuperTrend (21, 1)' });
        const btn142 = screen.getByRole('button', { name: 'SuperTrend (14, 2)' });

        expect(btn73).toHaveAttribute('aria-pressed', 'true');
        expect(btn211).toHaveAttribute('aria-pressed', 'false');
        expect(btn142).toHaveAttribute('aria-pressed', 'true');

        fireEvent.click(btn211);
        expect(onToggle).toHaveBeenCalledWith(indicatorKey(configs[1]));
    });

    it('returns null when configs is empty and no children provided', () => {
        const { container } = render(
            <IndicatorControls configs={[]} enabled={new Set()} onToggle={vi.fn()} />
        );
        expect(container.firstChild).toBeNull();
    });
});
