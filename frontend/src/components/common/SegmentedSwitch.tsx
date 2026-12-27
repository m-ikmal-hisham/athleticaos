import { useRef, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { clsx } from 'clsx';

export interface SegmentedSwitchOption<T extends string> {
    value: T;
    label: string;
    count?: number;
}

export interface SegmentedSwitchProps<T extends string> {
    value: T;
    onChange: (value: T) => void;
    options: ReadonlyArray<SegmentedSwitchOption<T>>;
    ariaLabel: string;
    className?: string;
}

export function SegmentedSwitch<T extends string>({
    value,
    onChange,
    options,
    ariaLabel,
    className,
}: SegmentedSwitchProps<T>) {
    const buttonRefs = useRef<(HTMLButtonElement | null)[]>([]);

    const handleKeyDown = (e: ReactKeyboardEvent<HTMLDivElement>) => {
        const currentIndex = options.findIndex((opt) => opt.value === value);
        let nextIndex = -1;

        if (e.key === 'ArrowRight' || e.key === 'ArrowDown') {
            nextIndex = (currentIndex + 1) % options.length;
        } else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') {
            nextIndex = (currentIndex - 1 + options.length) % options.length;
        } else if (e.key === 'Home') {
            nextIndex = 0;
        } else if (e.key === 'End') {
            nextIndex = options.length - 1;
        }

        if (nextIndex < 0) return;

        e.preventDefault();
        const nextOption = options[nextIndex];
        if (nextOption && nextOption.value !== value) {
            onChange(nextOption.value);
        }
        buttonRefs.current[nextIndex]?.focus();
    };

    return (
        <div
            role="radiogroup"
            aria-label={ariaLabel}
            onKeyDown={handleKeyDown}
            className={clsx(
                'inline-flex items-center p-1 rounded-xl bg-surface-sunken border border-line-subtle',
                className,
            )}
        >
            {options.map((option, index) => {
                const isSelected = option.value === value;
                return (
                    <button
                        key={option.value}
                        ref={(el) => {
                            buttonRefs.current[index] = el;
                        }}
                        type="button"
                        role="radio"
                        aria-checked={isSelected}
                        tabIndex={isSelected ? 0 : -1}
                        onClick={() => {
                            if (!isSelected) onChange(option.value);
                        }}
                        className={clsx(
                            'min-h-[44px] px-3.5 py-1.5 rounded-lg text-xs font-semibold whitespace-nowrap transition-colors flex items-center justify-center gap-1.5',
                            'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                            isSelected
                                ? 'bg-navy text-white shadow-sm'
                                : 'text-content-secondary hover:text-content-primary',
                        )}
                    >
                        <span>{option.label}</span>
                        {option.count !== undefined && (
                            <span
                                className={clsx(
                                    'px-1.5 py-0.5 rounded-full text-xs font-bold tabular-nums leading-none',
                                    isSelected
                                        ? 'bg-white/20 text-white'
                                        : 'bg-black/6 dark:bg-white/10 text-content-secondary',
                                )}
                            >
                                {option.count}
                            </span>
                        )}
                    </button>
                );
            })}
        </div>
    );
}
