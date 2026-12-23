import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { clsx } from 'clsx';

export interface RecordCardField {
    label: string;
    value?: ReactNode;
    fullWidth?: boolean;
}

export interface RecordCardProps {
    title: ReactNode;
    subtitle?: ReactNode;
    status?: ReactNode;
    leading?: ReactNode;
    fields?: RecordCardField[];
    body?: ReactNode;
    actions?: ReactNode;
    to?: string;
    onClick?: () => void;
    dense?: boolean;
    className?: string;
}

export interface RecordCardListProps {
    children: ReactNode;
    className?: string;
    'aria-label'?: string;
}

const isPresent = (value: ReactNode): boolean => {
    if (value === null || value === undefined || value === false) return false;
    if (typeof value === 'string' && value.trim() === '') return false;
    return true;
};

const STRETCHED_TRIGGER_CLASS =
    "inline min-h-0 text-left font-semibold text-content-primary break-words focus-visible:outline-none after:content-[''] after:absolute after:inset-0 after:rounded-[14px] focus-visible:after:ring-2 focus-visible:after:ring-navy dark:focus-visible:after:ring-navy-tint focus-visible:after:ring-offset-2 focus-visible:after:ring-offset-surface-page";

export function RecordCardList({ children, className, 'aria-label': ariaLabel }: RecordCardListProps) {
    return (
        <ul aria-label={ariaLabel} className={clsx('list-none p-0 m-0 space-y-3', className)}>
            {children}
        </ul>
    );
}

export function RecordCard({
    title,
    subtitle,
    status,
    leading,
    fields,
    body,
    actions,
    to,
    onClick,
    dense = false,
    className,
}: RecordCardProps) {
    const visibleFields = (fields ?? []).filter((field) => isPresent(field.value));
    const isInteractive = Boolean(to || onClick);

    const renderedTitle = to ? (
        <Link to={to} className={STRETCHED_TRIGGER_CLASS}>
            {title}
        </Link>
    ) : onClick ? (
        <button type="button" onClick={onClick} className={STRETCHED_TRIGGER_CLASS}>
            {title}
        </button>
    ) : (
        <div className="font-semibold text-content-primary break-words">
            {title}
        </div>
    );

    return (
        <li
            className={clsx(
                'relative bg-surface-card border border-line-subtle rounded-[14px] text-content-primary min-w-0',
                dense ? 'p-3' : 'p-4',
                className
            )}
        >
            <div className="flex items-start gap-3 min-w-0">
                {leading && (
                    <div className={clsx('shrink-0', isInteractive && 'relative z-10')}>
                        {leading}
                    </div>
                )}

                <div className="flex-1 min-w-0 flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                    <div className="flex-1 basis-40 min-w-0">
                        {renderedTitle}
                        {isPresent(subtitle) && (
                            <div className="mt-0.5 text-xs text-content-secondary break-words">
                                {subtitle}
                            </div>
                        )}
                    </div>
                    {isPresent(status) && (
                        <div className="shrink-0 max-w-full">
                            {status}
                        </div>
                    )}
                </div>
            </div>

            {visibleFields.length > 0 && (
                <dl
                    className={clsx(
                        'grid grid-cols-2 gap-x-4 gap-y-2.5 text-sm',
                        dense ? 'mt-2' : 'mt-3'
                    )}
                >
                    {visibleFields.map((field) => (
                        <div
                            key={field.label}
                            className={clsx('min-w-0', field.fullWidth && 'col-span-2')}
                        >
                            <dt className="text-label text-content-tertiary">{field.label}</dt>
                            <dd className="mt-0.5 text-content-primary break-words [overflow-wrap:anywhere]">
                                {field.value}
                            </dd>
                        </div>
                    ))}
                </dl>
            )}

            {body && (
                <div className={clsx('min-w-0', dense ? 'mt-1.5' : 'mt-3')}>
                    {body}
                </div>
            )}

            {actions && (
                <div
                    className={clsx(
                        'relative z-10 flex flex-wrap items-center justify-end gap-2',
                        dense
                            ? 'mt-2 pt-2 border-t border-line-subtle'
                            : 'mt-3 pt-3 border-t border-line-subtle'
                    )}
                >
                    {actions}
                </div>
            )}
        </li>
    );
}
