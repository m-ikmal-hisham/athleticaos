import { Suspense, lazy, useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { useUIStore } from '@/store/ui.store';
import {
    isAdminParticlesBusyRoute,
    useAdminParticlesEnabled,
} from '@/config/adminParticles';

const AdminParticles = lazy(() => import('@/components/admin/AdminParticles'));

export interface AdminParticlesLayerProps {
    /** When true, pause particle animation on busy admin routes (/dashboard/matches/*). */
    checkBusyRoutes?: boolean;
}

/**
 * Gated, lazy-loaded Canvas 2D particle layer shared by AppLayout and AuthLayout.
 * Does not fetch the AdminParticles chunk when disabled or on initial entry to a busy route.
 */
export function AdminParticlesLayer({ checkBusyRoutes = false }: AdminParticlesLayerProps) {
    const location = useLocation();
    const overlayCount = useUIStore((s) => s.overlayCount);
    const particlesEnabled = useAdminParticlesEnabled(location.search);
    const isBusyRoute = checkBusyRoutes && isAdminParticlesBusyRoute(location.pathname);

    const [mounted, setMounted] = useState(() => particlesEnabled && !isBusyRoute);

    useEffect(() => {
        if (particlesEnabled && !isBusyRoute) {
            setMounted(true);
            return;
        }
        if (!particlesEnabled && mounted) {
            const timer = setTimeout(() => setMounted(false), 320);
            return () => clearTimeout(timer);
        }
    }, [particlesEnabled, isBusyRoute, mounted]);

    if (!mounted) {
        return null;
    }

    return (
        <Suspense fallback={null}>
            <AdminParticles
                paused={isBusyRoute || overlayCount > 0}
                active={particlesEnabled}
            />
        </Suspense>
    );
}
