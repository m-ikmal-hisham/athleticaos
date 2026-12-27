import type { FixturesView } from '@/utils/fixtureGrouping';
import { SegmentedSwitch } from './SegmentedSwitch';

export interface FixturesViewSwitchProps {
    value: FixturesView;
    onChange: (value: FixturesView) => void;
    ariaLabel: string;
    byVenueLabel: string;
    byOrderLabel: string;
    className?: string;
}

export function FixturesViewSwitch({
    value,
    onChange,
    ariaLabel,
    byVenueLabel,
    byOrderLabel,
    className,
}: FixturesViewSwitchProps) {
    return (
        <SegmentedSwitch<FixturesView>
            value={value}
            onChange={onChange}
            ariaLabel={ariaLabel}
            className={className}
            options={[
                { value: 'venue', label: byVenueLabel },
                { value: 'order', label: byOrderLabel },
            ]}
        />
    );
}
