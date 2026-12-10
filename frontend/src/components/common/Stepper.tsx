import { ReactNode } from 'react';
import { clsx } from 'clsx';
import { Button } from '@/components/Button';

export interface StepItem {
    id: string;
    label: string;
    description?: string;
}

export interface StepperProps {
    steps: StepItem[];
    /** 0-based index of the current step. Pass steps.length (or higher) when all steps are completed. */
    currentIndex: number;
    /** Optional explicit set of completed step IDs; otherwise all steps before currentIndex are completed. */
    completed?: ReadonlySet<string>;
    /** Layout direction; 'auto' renders vertical below sm (<640px) and horizontal from sm upward. */
    orientation?: 'horizontal' | 'vertical' | 'auto';
    /** Called only when a completed step is clicked. */
    onStepClick?: (index: number) => void;
    /** Optional footer slot (e.g. <StepperFooter />). */
    footer?: ReactNode;
    /** Accessible label for the progress landmark. */
    ariaLabel?: string;
    className?: string;
}

type StepStatus = 'done' | 'current' | 'upcoming';

function getStepStatus(
    step: StepItem,
    index: number,
    currentIndex: number,
    completed?: ReadonlySet<string>
): StepStatus {
    if (index === currentIndex) return 'current';
    if (completed ? completed.has(step.id) : index < currentIndex) return 'done';
    return 'upcoming';
}

const STATUS_SR_TEXT: Record<StepStatus, string> = {
    done: 'Completed',
    current: 'Current',
    upcoming: 'Not started',
};

function StepTickIcon() {
    return (
        <svg
            viewBox="0 0 16 16"
            fill="none"
            className="w-4 h-4"
            aria-hidden="true"
        >
            <path
                d="M3.25 8.5L6.5 11.75L12.75 4.5"
                stroke="currentColor"
                strokeWidth="2.2"
                strokeLinecap="round"
                strokeLinejoin="round"
                className="stepper-tick-path"
            />
        </svg>
    );
}

export function Stepper({
    steps,
    currentIndex,
    completed,
    orientation = 'auto',
    onStepClick,
    footer,
    ariaLabel = 'Progress',
    className,
}: StepperProps) {
    const isHorizontal = orientation === 'horizontal';
    const isVertical = orientation === 'vertical';
    const isAuto = orientation === 'auto';

    return (
        <div className={clsx('w-full', className)}>
            <nav aria-label={ariaLabel}>
                <ol
                    className={clsx(
                        'm-0 p-0 list-none flex',
                        isHorizontal && 'flex-row items-start',
                        isVertical && 'flex-col',
                        isAuto && 'flex-col sm:flex-row sm:items-start'
                    )}
                >
                    {steps.map((step, index) => {
                        const status = getStepStatus(step, index, currentIndex, completed);
                        const isLast = index === steps.length - 1;
                        const isConnectorSolid = status === 'done';
                        const isClickable = status === 'done' && Boolean(onStepClick);

                        const connectorColor = isConnectorSolid
                            ? 'border-solid border-navy dark:border-navy-tint'
                            : 'border-dashed border-line-strong';

                        const circleNode = (
                            <span
                                aria-hidden="true"
                                className={clsx(
                                    'relative z-10 w-9 h-9 rounded-full flex items-center justify-center text-sm font-semibold tabular-nums shrink-0',
                                    'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                                    status === 'done' &&
                                        'bg-navy text-white',
                                    status === 'current' &&
                                        'bg-navy text-white ring-4 ring-navy/20 dark:ring-navy-tint/30',
                                    status === 'upcoming' &&
                                        'bg-surface-card border-2 border-line-strong text-content-tertiary'
                                )}
                            >
                                {status === 'done' ? <StepTickIcon /> : index + 1}
                            </span>
                        );

                        const labelNode = (
                            <span
                                className={clsx(
                                    'flex flex-col min-w-0',
                                    isHorizontal && 'items-center text-center mt-2',
                                    isVertical && 'items-start text-left pt-1.5',
                                    isAuto &&
                                        'items-start text-left pt-1.5 sm:items-center sm:text-center sm:pt-0 sm:mt-2'
                                )}
                            >
                                <span
                                    className={clsx(
                                        'text-sm leading-tight',
                                        'motion-safe:transition-colors motion-safe:duration-200 motion-reduce:transition-none',
                                        status === 'current' &&
                                            'font-bold text-content-primary',
                                        status === 'done' &&
                                            'font-medium text-navy dark:text-navy-tint',
                                        status === 'upcoming' &&
                                            'font-medium text-content-tertiary'
                                    )}
                                >
                                    {step.label}
                                </span>
                                {step.description && (
                                    <span className="text-xs text-content-secondary mt-0.5 leading-snug">
                                        {step.description}
                                    </span>
                                )}
                                <span className="sr-only">
                                    {`, ${STATUS_SR_TEXT[status]}`}
                                </span>
                            </span>
                        );

                        const stepBodyClass = clsx(
                            'flex min-h-[44px] rounded-xl',
                            isHorizontal && 'flex-col items-center px-2',
                            isVertical && 'flex-row items-start gap-3.5 pr-2',
                            isAuto &&
                                'flex-row items-start gap-3.5 pr-2 sm:flex-col sm:items-center sm:gap-0 sm:px-2'
                        );

                        return (
                            <li
                                key={step.id}
                                aria-current={status === 'current' ? 'step' : undefined}
                                className={clsx(
                                    'relative',
                                    isHorizontal && 'flex-1 flex flex-col items-center',
                                    isVertical && 'pb-6 last:pb-0',
                                    isAuto &&
                                        'pb-6 last:pb-0 sm:pb-0 sm:flex-1 sm:flex sm:flex-col sm:items-center'
                                )}
                            >
                                {/* Horizontal connector (for horizontal or auto >= sm) */}
                                {!isLast && (isHorizontal || isAuto) && (
                                    <span
                                        aria-hidden="true"
                                        className={clsx(
                                            'absolute top-[17px] left-[calc(50%+22px)] w-[calc(100%-44px)] border-t-2 pointer-events-none',
                                            'motion-safe:transition-colors motion-safe:duration-200 motion-reduce:transition-none',
                                            isAuto && 'hidden sm:block',
                                            connectorColor
                                        )}
                                    />
                                )}

                                {/* Vertical connector (for vertical or auto < sm) */}
                                {!isLast && (isVertical || isAuto) && (
                                    <span
                                        aria-hidden="true"
                                        className={clsx(
                                            'absolute left-[17px] top-[40px] bottom-[4px] border-l-2 pointer-events-none',
                                            'motion-safe:transition-colors motion-safe:duration-200 motion-reduce:transition-none',
                                            isAuto && 'sm:hidden',
                                            connectorColor
                                        )}
                                    />
                                )}

                                {isClickable ? (
                                    <button
                                        type="button"
                                        onClick={() => onStepClick?.(index)}
                                        className={clsx(
                                            stepBodyClass,
                                            'cursor-pointer group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint focus-visible:ring-offset-2'
                                        )}
                                    >
                                        {circleNode}
                                        {labelNode}
                                    </button>
                                ) : (
                                    <div className={stepBodyClass}>
                                        {circleNode}
                                        {labelNode}
                                    </div>
                                )}
                            </li>
                        );
                    })}
                </ol>
            </nav>

            {footer && <div className="mt-6">{footer}</div>}
        </div>
    );
}

export interface StepperFooterProps {
    onBack?: () => void;
    onNext?: () => void;
    canGoBack?: boolean;
    canGoNext?: boolean;
    isLastStep?: boolean;
    backLabel?: string;
    nextLabel?: string;
    finishLabel?: string;
    isLoading?: boolean;
    className?: string;
}

export function StepperFooter({
    onBack,
    onNext,
    canGoBack = true,
    canGoNext = true,
    isLastStep = false,
    backLabel = 'Back',
    nextLabel = 'Next',
    finishLabel = 'Finish',
    isLoading = false,
    className,
}: StepperFooterProps) {
    return (
        <div
            className={clsx(
                'flex items-center justify-between gap-3 pt-4 border-t border-line-subtle',
                className
            )}
        >
            <Button
                type="button"
                variant="secondary"
                onClick={onBack}
                disabled={!canGoBack || !onBack || isLoading}
            >
                {backLabel}
            </Button>
            <Button
                type="button"
                variant="primary"
                onClick={onNext}
                disabled={!canGoNext || !onNext}
                isLoading={isLoading}
            >
                {isLastStep ? finishLabel : nextLabel}
            </Button>
        </div>
    );
}
