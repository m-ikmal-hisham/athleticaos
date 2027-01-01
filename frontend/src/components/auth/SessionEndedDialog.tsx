import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Modal } from '@/components/Modal';
import { Button } from '@/components/Button';
import { useAuthStore } from '@/store/auth.store';
import { router } from '@/routes/AppRoutes';

export const SessionEndedDialog = () => {
    const { t } = useTranslation('auth');
    const isOpen = useAuthStore((s) => s.sessionEndedDialogOpen);
    const dismissSessionEndedDialog = useAuthStore((s) => s.dismissSessionEndedDialog);
    const proceedToSignIn = useAuthStore((s) => s.proceedToSignIn);

    const stayButtonRef = useRef<HTMLButtonElement>(null);
    const previousFocusRef = useRef<HTMLElement | null>(null);
    const wasOpenRef = useRef(false);

    // Capture-phase Escape handler so pressing Escape closes only this dialog and not any modal behind it.
    useEffect(() => {
        if (!isOpen) return;

        const handleKeyDown = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                event.preventDefault();
                dismissSessionEndedDialog();
            }
        };

        window.addEventListener('keydown', handleKeyDown, true);
        return () => window.removeEventListener('keydown', handleKeyDown, true);
    }, [isOpen, dismissSessionEndedDialog]);

    // Move focus to "Stay on this page" when opened, and restore focus to the prior element on close.
    useEffect(() => {
        if (isOpen && !wasOpenRef.current) {
            previousFocusRef.current =
                document.activeElement instanceof HTMLElement ? document.activeElement : null;
            stayButtonRef.current?.focus();
        } else if (!isOpen && wasOpenRef.current) {
            const previous = previousFocusRef.current;
            previousFocusRef.current = null;
            if (previous && previous.isConnected) {
                previous.focus();
            }
        }
        wasOpenRef.current = isOpen;
    }, [isOpen]);

    const handleSignIn = () => {
        const { pathname, search, hash } = router.state.location;
        const savedLocation = { pathname, search, hash };
        previousFocusRef.current = null;
        proceedToSignIn();
        router.navigate('/login', { state: { from: savedLocation } });
    };

    return (
        <Modal
            isOpen={isOpen}
            onClose={dismissSessionEndedDialog}
            title={t('sessionEnded.title')}
            size="sm"
        >
            <div className="space-y-6">
                <p className="text-black/72 dark:text-white/72 leading-relaxed">
                    {t('sessionEnded.message')}
                </p>

                <div className="flex gap-3 justify-end pt-2">
                    <Button
                        ref={stayButtonRef}
                        type="button"
                        variant="secondary"
                        onClick={dismissSessionEndedDialog}
                    >
                        {t('sessionEnded.stayOnPage')}
                    </Button>
                    <Button
                        type="button"
                        variant="primary"
                        onClick={handleSignIn}
                    >
                        {t('sessionEnded.signIn')}
                    </Button>
                </div>
            </div>
        </Modal>
    );
};
