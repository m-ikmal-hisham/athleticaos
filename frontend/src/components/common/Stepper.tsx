import { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { clsx } from 'clsx';
import { Button } from '@/components/Button';

export interface StepItem {
    id: string;
    label: string;
    shortLabel?: string;
    description?: string;
}

export type StepStatus = 'done' | 'current' | 'upcoming';

export interface StepperProps {
    steps: StepItem[];
    /** 0-based index of the current step. Pass steps.length (or higher) when all steps are completed. */
    currentIndex: number;
    /** Optional explicit set of completed step IDs; otherwise all steps before currentIndex are completed. */
    completed?: ReadonlySet<string>;
    /** Layout direction; 'auto' renders a compact horizontal row + summary below sm (<640px) and full horizontal from sm upward. */
    orientation?: 'horizontal' | 'vertical' | 'auto';
    /** Which steps are clickable when onStepClick is provided. Defaults to 'completed'. */
    clickableSteps?: 'completed' | 'all';
    /** Called when a clickable step is clicked. */
    onStepClick?: (index: number) => void;
    /** Optional footer slot (e.g. <StepperFooter />). */
    footer?: ReactNode;
    /** Accessible label for the progress landmark. */
    ariaLabel?: string;
    /** Optional override for screen-reader status labels. */
    statusLabels?: Partial<Record<StepStatus, string>>;
    /** Tighter vertical spacing (used when sticky at the top of a scroll container). */
    compact?: boolean;
    className?: string;
}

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

const DEFAULT_STATUS_SR_TEXT: Record<StepStatus, string> = {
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
    clickableSteps = 'completed',
    onStepClick,
    footer,
    ariaLabel,
    statusLabels,
    compact = false,
    className,
}: StepperProps) {
    const { t } = useTranslation('admin');
    const isHorizontal = orientation === 'horizontal';
    const isVertical = orientation === 'vertical';
    const isAuto = orientation === 'auto';

    const resolvedAriaLabel =
        ariaLabel ?? t('stepper.ariaLabel', { defaultValue: 'Progress' });

    const resolvedStatusLabels: Record<StepStatus, string> = {
        done:
            statusLabels?.done ??
            t('stepper.status.done', { defaultValue: DEFAULT_STATUS_SR_TEXT.done }),
        current:
            statusLabels?.current ??
            t('stepper.status.current', { defaultValue: DEFAULT_STATUS_SR_TEXT.current }),
        upcoming:
            statusLabels?.upcoming ??
            t('stepper.status.upcoming', { defaultValue: DEFAULT_STATUS_SR_TEXT.upcoming }),
    };

    const activeStepIndex = steps.length > 0 ? Math.min(Math.max(currentIndex, 0), steps.length - 1) : 0;
    const activeStep = steps[activeStepIndex];
    const hasShortLabels = steps.some((step) => Boolean(step.shortLabel));

    return (
        <div className={clsx('w-full', className)}>
            <nav aria-label={resolvedAriaLabel}>
                <ol
                    className={clsx(
                        'm-0 p-0 list-none flex',
                        isHorizontal && 'flex-row items-start',
                        isVertical && 'flex-col',
                        isAuto && 'flex-row items-start'
                    )}
                >
                    {steps.map((step, index) => {
                        const status = getStepStatus(step, index, currentIndex, completed);
                        const isCompleted = completed ? completed.has(step.id) : index < currentIndex;
                        const isLast = index === steps.length - 1;
                        const isConnectorSolid = status === 'done' || isCompleted;
                        const isClickable =
                            Boolean(onStepClick) &&
                            (clickableSteps === 'all' || status === 'done' || isCompleted);

                        const connectorColor = isConnectorSolid
                            ? 'border-solid border-navy dark:border-navy-tint'
                            : 'border-dashed border-line-strong';

                        const circleNode = (
                            <span
                                aria-hidden="true"
                                className={clsx(
                                    'relative z-10 rounded-full flex items-center justify-center font-semibold tabular-nums shrink-0',
                                    compact
                                        ? isAuto
                                            ? 'w-6 h-6 text-xs sm:w-7 sm:h-7'
                                            : 'w-7 h-7 text-xs'
                                        : isAuto
                                            ? 'w-7 h-7 text-xs sm:w-9 sm:h-9 sm:text-sm'
                                            : 'w-9 h-9 text-sm',
                                    'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                                    (status === 'done' || (status === 'current' && isCompleted)) &&
                                        'bg-navy text-white',
                                    status === 'current' &&
                                        (compact
                                            ? 'bg-navy text-white ring-2 ring-navy/20 dark:ring-navy-tint/30'
                                            : isAuto
                                                ? 'bg-navy text-white ring-2 sm:ring-4 ring-navy/20 dark:ring-navy-tint/30'
                                                : 'bg-navy text-white ring-4 ring-navy/20 dark:ring-navy-tint/30'),
                                    status === 'upcoming' &&
                                        'bg-surface-card border-2 border-line-strong text-content-tertiary'
                                )}
                            >
                                {isCompleted ? <StepTickIcon /> : index + 1}
                            </span>
                        );

                        const shortText = step.shortLabel ?? step.label;
                        const hasDistinctShort = Boolean(step.shortLabel && step.shortLabel !== step.label);

                        const labelTextColor = clsx(
                            'motion-safe:transition-colors motion-safe:duration-200 motion-reduce:transition-none',
                            status === 'current' && 'font-bold text-content-primary',
                            status === 'done' && 'font-medium text-navy dark:text-navy-tint',
                            status === 'upcoming' && 'font-medium text-content-tertiary'
                        );

                        const labelNode = (
                            <span
                                className={clsx(
                                    isHorizontal &&
                                        clsx(
                                            'flex flex-col min-w-0 items-center text-center',
                                            compact ? 'mt-1' : 'mt-2'
                                        ),
                                    isVertical && 'flex flex-col min-w-0 items-start text-left pt-1.5',
                                    isAuto &&
                                        clsx(
                                            'flex flex-col min-w-0 items-center text-center',
                                            compact ? 'mt-0.5 sm:mt-1' : 'mt-1 sm:mt-2'
                                        )
                                )}
                            >
                                {isAuto ? (
                                    <>
                                        <span
                                            aria-hidden={hasDistinctShort ? 'true' : undefined}
                                            className={clsx(
                                                'lg:hidden text-xs leading-tight whitespace-nowrap',
                                                labelTextColor
                                            )}
                                        >
                                            {shortText}
                                        </span>
                                        <span
                                            className={clsx(
                                                hasDistinctShort
                                                    ? 'sr-only lg:not-sr-only'
                                                    : 'hidden lg:inline',
                                                compact ? 'text-xs leading-tight' : 'text-sm leading-tight',
                                                labelTextColor
                                            )}
                                        >
                                            {step.label}
                                        </span>
                                    </>
                                ) : (
                                    <span
                                        className={clsx(
                                            compact ? 'text-xs leading-tight' : 'text-sm leading-tight',
                                            labelTextColor
                                        )}
                                    >
                                        {step.label}
                                    </span>
                                )}
                                {step.description && !compact && (
                                    <span
                                        className={clsx(
                                            'text-xs text-content-secondary mt-0.5 leading-snug',
                                            isAuto && 'hidden lg:inline'
                                        )}
                                    >
                                        {step.description}
                                    </span>
                                )}
                                <span className="sr-only">
                                    {`, ${resolvedStatusLabels[status]}`}
                                </span>
                            </span>
                        );

                        const stepBodyClass = clsx(
                            'flex min-h-[44px] rounded-xl',
                            isHorizontal && 'flex-col items-center px-2',
                            isVertical && 'flex-row items-start gap-3.5 pr-2',
                            isAuto &&
                                clsx(
                                    'flex-col items-center justify-start px-0.5 sm:px-2',
                                    compact ? 'pt-0.5' : 'pt-1'
                                )
                        );

                        return (
                            <li
                                key={step.id}
                                aria-current={status === 'current' ? 'step' : undefined}
                                className={clsx(
                                    'relative',
                                    (isHorizontal || isAuto) && 'flex-1 flex flex-col items-center',
                                    isVertical && 'pb-6 last:pb-0'
                                )}
                            >
                                {/* Horizontal connector (for horizontal or auto) */}
                                {!isLast && (isHorizontal || isAuto) && (
                                    <span
                                        aria-hidden="true"
                                        className={clsx(
                                            'absolute border-t-2 pointer-events-none',
                                            'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                                            isHorizontal &&
                                                (compact
                                                    ? 'top-[13px] left-[calc(50%+18px)] w-[calc(100%-36px)]'
                                                    : 'top-[17px] left-[calc(50%+22px)] w-[calc(100%-44px)]'),
                                            isAuto &&
                                                (compact
                                                    ? 'top-[13px] left-[calc(50%+15px)] w-[calc(100%-30px)] sm:top-[15px] sm:left-[calc(50%+18px)] sm:w-[calc(100%-36px)]'
                                                    : 'top-[17px] left-[calc(50%+18px)] w-[calc(100%-36px)] sm:top-[21px] sm:left-[calc(50%+22px)] sm:w-[calc(100%-44px)]'),
                                            connectorColor
                                        )}
                                    />
                                )}

                                {/* Vertical connector (for vertical only) */}
                                {!isLast && isVertical && (
                                    <span
                                        aria-hidden="true"
                                        className={clsx(
                                            'absolute left-[17px] top-[40px] bottom-[4px] border-l-2 pointer-events-none',
                                            'motion-safe:transition-colors motion-safe:duration-200 motion-reduce:transition-none',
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
                {isAuto && activeStep && !hasShortLabels && (
                    <p
                        aria-hidden="true"
                        className={clsx(
                            'sm:hidden text-center text-xs font-medium text-content-secondary tabular-nums leading-4',
                            'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                            compact ? '-mt-0.5' : 'mt-1.5'
                        )}
                    >
                        {t('stepper.compactSummary', {
                            current: activeStepIndex + 1,
                            total: steps.length,
                            label: activeStep.label,
                            defaultValue: 'Step {{current}} of {{total}} · {{label}}',
                        })}
                    </p>
                )}
            </nav>

            {footer && <div className="mt-6">{footer}</div>}
        </div>
    );
}

export interface StepperFooterProps {
    onBack?: () => void;
    onNext?: () => void;
    onCancel?: () => void;
    canGoBack?: boolean;
    canGoNext?: boolean;
    isLastStep?: boolean;
    backLabel?: string;
    nextLabel?: string;
    finishLabel?: string;
    cancelLabel?: string;
    isLoading?: boolean;
    className?: string;
}

export function StepperFooter({
    onBack,
    onNext,
    onCancel,
    canGoBack = true,
    canGoNext = true,
    isLastStep = false,
    backLabel = 'Back',
    nextLabel = 'Next',
    finishLabel = 'Finish',
    cancelLabel = 'Cancel',
    isLoading = false,
    className,
}: StepperFooterProps) {
    return (
        <div
            className={clsx(
                'flex flex-wrap items-center justify-between gap-3 pt-4 border-t border-line-subtle',
                className
            )}
        >
            <div className="flex items-center gap-2">
                {onCancel && (
                    <Button
                        type="button"
                        variant="ghost"
                        onClick={onCancel}
                        disabled={isLoading}
                    >
                        {cancelLabel}
                    </Button>
                )}
                <Button
                    type="button"
                    variant="secondary"
                    onClick={onBack}
                    disabled={!canGoBack || !onBack || isLoading}
                >
                    {backLabel}
                </Button>
            </div>
            <Button
                type="button"
                variant="primary"
                onClick={onNext}
                disabled={!canGoNext || !onNext}
                isLoading={isLoading}
                className="ml-auto"
            >
                {isLastStep ? finishLabel : nextLabel}
            </Button>
        </div>
    );
}
