import { Fragment, ReactNode, useEffect, useId } from 'react';
import { createPortal } from 'react-dom';
import { X } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { useUIStore } from '@/store/ui.store';

interface ModalProps {
    isOpen: boolean;
    onClose: () => void;
    title?: string;
    ariaLabel?: string;
    children: ReactNode;
    size?: 'sm' | 'md' | 'lg' | 'xl';
    /** Solid by default (forms/confirm dialogs); 'float' for Liquid Glass pop-overs (quick search, profile, switcher). */
    surface?: 'solid' | 'float';
}

export const Modal = ({ isOpen, onClose, title, ariaLabel, children, size = 'md', surface = 'solid' }: ModalProps) => {
    const titleId = useId();
    // Overlay counter only follows open/close. Keeping it out of the onClose effect matters:
    // callers often pass an inline onClose, and a store write on every re-render loops forever.
    useEffect(() => {
        if (!isOpen) return;
        const { incrementOverlayCount, decrementOverlayCount } = useUIStore.getState();
        incrementOverlayCount();
        return () => decrementOverlayCount();
    }, [isOpen]);

    useEffect(() => {
        if (!isOpen) return;

        const handleKeyDown = (event: KeyboardEvent) => {
            if (event.defaultPrevented) return;
            if (event.key === 'Escape') {
                onClose();
            }
        };

        window.addEventListener('keydown', handleKeyDown);
        return () => {
            window.removeEventListener('keydown', handleKeyDown);
        };
    }, [isOpen, onClose]);

    if (!isOpen) return null;

    const sizes = {
        sm: 'max-w-md',
        md: 'max-w-lg',
        lg: 'max-w-2xl',
        xl: 'max-w-4xl',
    };

    return createPortal(
        <Fragment>
            {/* Backdrop: un-blurred dim scrim for float glass dialogs (at most one blurred layer) */}
            <div
                className={clsx(
                    'fixed inset-0 z-40 motion-safe:animate-fade-in',
                    surface === 'float'
                        ? 'bg-black/35 dark:bg-black/50'
                        : 'bg-black/60 backdrop-blur-sm'
                )}
                onClick={onClose}
            />

            {/* Modal Dialog */}
            <div
                className="fixed inset-0 z-50 flex items-center justify-center p-4 overflow-y-auto"
            >
                <div
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby={title ? titleId : undefined}
                    aria-label={!title ? ariaLabel : undefined}
                    onClick={(e) => e.stopPropagation()}
                    className={clsx(
                        'w-full motion-safe:animate-scale-in my-8 p-0 max-h-[90vh] overflow-y-auto rounded-[20px] text-content-primary',
                        surface === 'float'
                            ? 'lg-float'
                            : 'bg-surface-card border border-line-subtle shadow-lg',
                        sizes[size]
                    )}
                >
                    {/* Header */}
                    {title && (
                        <div className="flex items-center justify-between p-6 border-b border-line-subtle">
                            <h2 id={titleId} className="text-xl font-semibold text-black dark:text-white">{title}</h2>
                            <button
                                type="button"
                                onClick={onClose}
                                className="text-black/60 dark:text-white/60 hover:text-black dark:hover:text-white transition-colors p-1.5 rounded-lg hover:bg-black/4 dark:hover:bg-white/6"
                                aria-label="Close"
                            >
                                <X className="w-5 h-5" />
                            </button>
                        </div>
                    )}

                    {/* Content */}
                    <div className={title ? "p-6" : ""}>{children}</div>
                </div>
            </div>
        </Fragment>,
        document.body
    );
};
