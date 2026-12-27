import React from 'react';
import { clsx } from 'clsx';

export interface PublicPageHeaderProps {
    title: React.ReactNode;
    intro?: React.ReactNode;
    eyebrow?: React.ReactNode;
    action?: React.ReactNode;
    align?: 'start' | 'center';
    className?: string;
}

export const PublicPageHeader = ({
    title,
    intro,
    eyebrow,
    action,
    align = 'start',
    className,
}: PublicPageHeaderProps) => {
    const isCenter = align === 'center';

    const content = (
        <div className={clsx('space-y-1.5 min-w-0', isCenter && 'text-center')}>
            {eyebrow && (
                <p className="text-label text-brand-text">
                    {eyebrow}
                </p>
            )}
            <h1 className="text-h1 text-content-primary">
                {title}
            </h1>
            {intro && (
                <p className={clsx('text-lead text-content-secondary max-w-[65ch]', isCenter && 'mx-auto')}>
                    {intro}
                </p>
            )}
        </div>
    );

    if (!action) {
        return <div className={clsx(isCenter && 'text-center', className)}>{content}</div>;
    }

    return (
        <div
            className={clsx(
                isCenter
                    ? 'flex flex-col items-center text-center gap-4'
                    : 'flex flex-col sm:flex-row sm:items-center justify-between gap-4',
                className
            )}
        >
            {content}
            <div className={clsx('shrink-0', isCenter && 'flex justify-center')}>
                {action}
            </div>
        </div>
    );
};
