import { Suspense, useState, useEffect, useMemo, useRef } from 'react';
import { Outlet, Link, ScrollRestoration, useLocation } from 'react-router-dom';
import { Swatches } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { useTranslation } from 'react-i18next';
import { useAuthStore } from '@/store/auth.store';
import { useUIStore } from '@/store/ui.store';
import { ProfilePopup } from '@/components/ProfilePopup';
import { useEffectiveTheme } from '@/hooks/useEffectiveTheme';
import { PageLoader } from '@/components/PageLoader';
import { EnvironmentRibbon } from '@/components/EnvironmentRibbon';
import { SITE_NAME } from '@/config/site';
import { useBrandingStore } from '@/store/branding.store';
import { getOrganisationById } from '@/api/organisations.api';
import { AdminNavItem, getVisibleAdminNavSections } from '@/config/adminNav';
import { AdminSidebar } from '@/components/admin/AdminSidebar';
import { AdminQuickSearch } from '@/components/admin/AdminQuickSearch';
import { AdminTabBar } from '@/components/admin/AdminTabBar';
import { AdminBrandBackground } from '@/components/admin/AdminBrandBackground';
import { AdminParticlesLayer } from '@/components/admin/AdminParticlesLayer';
import { TournamentSwitcher } from '@/components/admin/TournamentSwitcher';
import { ScrollToTopOnNavigate } from '@/components/common/ScrollToTopOnNavigate';
import { isFeatureEnabled } from '@/config/features';
import { TourProvider } from '@/components/tours/TourProvider';
import { TourOverlay } from '@/components/tours/TourOverlay';
import { TourWelcomeCard } from '@/components/tours/TourWelcomeCard';

function getAdminPageTitle(pathname: string, t: (key: string) => string): string {
    if (pathname === '/dashboard') return t('topBar.dashboard');
    if (pathname.startsWith('/dashboard/matches')) return t('topBar.matches');
    if (pathname.startsWith('/dashboard/tournaments')) return t('topBar.tournaments');
    if (pathname.startsWith('/dashboard/teams')) return t('topBar.teams');
    if (pathname.startsWith('/dashboard/players')) return t('topBar.players');
    if (pathname.startsWith('/dashboard/users')) return t('topBar.users');
    if (pathname.startsWith('/dashboard/organisations')) return t('topBar.organisations');
    if (pathname.startsWith('/dashboard/people')) return t('topBar.people');
    if (pathname.startsWith('/dashboard/competitions')) return t('topBar.competitions');
    if (pathname.startsWith('/dashboard/officials')) return t('topBar.officials');
    if (pathname.startsWith('/dashboard/stats')) return t('topBar.stats');
    if (pathname.startsWith('/dashboard/activity')) return t('topBar.activity');
    if (pathname.startsWith('/dashboard/you')) return t('topBar.you');
    if (pathname.startsWith('/dashboard/profile')) return t('topBar.profile');
    if (pathname.startsWith('/dashboard/federation')) return t('topBar.federation');
    if (pathname.startsWith('/dashboard/operations')) return t('topBar.operations');
    if (pathname.startsWith('/dashboard/analytics')) return t('topBar.analytics');
    if (pathname.startsWith('/dashboard/audience')) return t('topBar.audience');
    if (pathname.startsWith('/dashboard/monetization')) return t('topBar.monetization');
    if (import.meta.env.VITE_ENV !== 'production' && pathname.startsWith('/dashboard/ui-kit')) {
        return 'UI Kit';
    }
    return t('topBar.dashboard');
}

export const AppLayout = () => {
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', 'admin');

    const sidebarCollapsed = useUIStore((s) => s.sidebarCollapsed);
    const setSidebarCollapsed = useUIStore((s) => s.setSidebarCollapsed);
    const overlayCount = useUIStore((s) => s.overlayCount);

    // Default when sidebarCollapsed === null: icon rail below 1280px, expanded from 1280px
    const [isBelowXl, setIsBelowXl] = useState(() => {
        if (typeof window !== 'undefined') {
            return window.innerWidth < 1280;
        }
        return false;
    });

    // Follow width changes until the user explicitly toggles collapse
    useEffect(() => {
        if (sidebarCollapsed !== null || typeof window === 'undefined') return;
        const mq = window.matchMedia('(min-width: 1280px)');
        const apply = () => setIsBelowXl(!mq.matches);
        apply();
        mq.addEventListener('change', apply);
        return () => mq.removeEventListener('change', apply);
    }, [sidebarCollapsed]);

    const isCollapsed = sidebarCollapsed ?? isBelowXl;

    const [showProfilePopup, setShowProfilePopup] = useState(false);
    const [switcherOpen, setSwitcherOpen] = useState(false);
    const [quickSearchOpen, setQuickSearchOpen] = useState(false);
    const [topChrome, setTopChrome] = useState('0px');
    const searchTriggerRef = useRef<HTMLButtonElement>(null);
    const mobileHeaderRef = useRef<HTMLElement>(null);

    const location = useLocation();
    const { user, checkTokenValidity } = useAuthStore();
    const { setBrandingFromOrganisation, resetBranding, primaryColor, secondaryColor, accentColor, logoUrl: brandLogoUrl } = useBrandingStore();
    const effectiveTheme = useEffectiveTheme();
    const logoSrc = effectiveTheme === 'dark' ? '/athleticaos-logo-dark-x2.png' : '/athleticaos-logo-primary-x2.png';

    // Global Cmd+K / Ctrl+K shortcut for quick navigation search
    useEffect(() => {
        const handleKeyDown = (event: KeyboardEvent) => {
            if (event.defaultPrevented) return;
            if (
                (event.metaKey || event.ctrlKey) &&
                !event.altKey &&
                !event.shiftKey &&
                event.key.toLowerCase() === 'k'
            ) {
                event.preventDefault();
                setQuickSearchOpen((prev) => {
                    if (prev) return false;
                    if (useUIStore.getState().overlayCount > 0) return false;
                    return true;
                });
            }
        };

        window.addEventListener('keydown', handleKeyDown);
        return () => window.removeEventListener('keydown', handleKeyDown);
    }, []);

    // Check token validity on mount
    useEffect(() => {
        checkTokenValidity();
    }, [checkTokenValidity]);

    // Scope admin-only styles to body so portalled modals are included
    useEffect(() => {
        document.body.classList.add('admin-shell');
        return () => document.body.classList.remove('admin-shell');
    }, []);

    // Initialize Branding
    useEffect(() => {
        const initBranding = async () => {
            if (user?.roles?.includes('ROLE_SUPER_ADMIN')) {
                resetBranding();
                return;
            }

            // eslint-disable-next-line @typescript-eslint/no-explicit-any
            if (user && (user as any).organisationId) {
                try {
                    // eslint-disable-next-line @typescript-eslint/no-explicit-any
                    const org = await getOrganisationById((user as any).organisationId);
                    setBrandingFromOrganisation(org);
                } catch (e) {
                    console.warn("Failed to load organisation branding", e);
                    resetBranding();
                }
            } else {
                resetBranding();
            }
        };

        if (user) {
            initBranding();
        } else {
            resetBranding();
        }
    }, [user, setBrandingFromOrganisation, resetBranding]);

    // Apply Branding to CSS Variables
    useEffect(() => {
        const root = document.documentElement;
        if (primaryColor) root.style.setProperty('--brand-primary', primaryColor);
        else root.style.removeProperty('--brand-primary');

        if (secondaryColor) root.style.setProperty('--brand-secondary', secondaryColor);
        else root.style.removeProperty('--brand-secondary');

        if (accentColor) root.style.setProperty('--brand-accent', accentColor);
        else root.style.removeProperty('--brand-accent');
    }, [primaryColor, secondaryColor, accentColor]);

    const visibleSections = useMemo(() => {
        const base = getVisibleAdminNavSections(user);
        if (import.meta.env.VITE_ENV !== 'production') {
            const uiKitItem: AdminNavItem = {
                key: 'uiKit',
                label: 'UI Kit',
                path: '/dashboard/ui-kit',
                icon: <Swatches className="w-5 h-5" />,
                iconFilled: <Swatches className="w-5 h-5" weight="fill" />,
            };
            const opsIndex = base.findIndex((section) => section.title === 'Operations');
            if (opsIndex >= 0) {
                return base.map((section, idx) =>
                    idx === opsIndex
                        ? { ...section, items: [...section.items, uiKitItem] }
                        : section
                );
            }
            return [...base, { title: 'Operations', items: [uiKitItem] }];
        }
        return base;
    }, [user]);

    const pageTitle = getAdminPageTitle(location.pathname, t);

    // Calculate bottom space: tab bar (64px) + accessory (60px) + safe area + 16px clearance
    const isAccessoryRoute =
        location.pathname === '/dashboard' ||
        location.pathname === '/dashboard/stats' ||
        location.pathname === '/dashboard/matches';
    const isAccessoryVisible = isAccessoryRoute && overlayCount === 0;

    const bottomChrome = isAccessoryVisible
        ? 'calc(140px + max(12px, env(safe-area-inset-bottom, 0px)))'
        : 'calc(80px + max(12px, env(safe-area-inset-bottom, 0px)))';

    // Measure the mobile/tablet sticky header (incl. safe area; 0px at >= lg where lg:hidden applies)
    // and sync --admin-top-chrome onto document.body like --admin-bottom-chrome.
    useEffect(() => {
        const header = mobileHeaderRef.current;
        if (!header) return;

        const update = () => {
            const height = Math.round(header.getBoundingClientRect().height);
            setTopChrome(`${height}px`);
        };
        update();

        if (typeof ResizeObserver === 'undefined') return;
        const observer = new ResizeObserver(update);
        observer.observe(header);
        return () => observer.disconnect();
    }, []);

    useEffect(() => {
        document.body.style.setProperty('--admin-top-chrome', topChrome);
    }, [topChrome]);

    useEffect(() => {
        return () => {
            document.body.style.removeProperty('--admin-top-chrome');
        };
    }, []);

    // Sync --admin-bottom-chrome onto document.body so portalled overlays can read it;
    // remove on unmount so it never leaks onto public pages.
    useEffect(() => {
        document.body.style.setProperty('--admin-bottom-chrome', bottomChrome);
    }, [bottomChrome]);

    useEffect(() => {
        return () => {
            document.body.style.removeProperty('--admin-bottom-chrome');
        };
    }, []);

    const guidedToursEnabled = isFeatureEnabled('guidedTours');

    return (
        <TourProvider>
            <div
                className="min-h-screen flex flex-col pl-[env(safe-area-inset-left,0px)] pr-[env(safe-area-inset-right,0px)]"
                style={
                    {
                        '--admin-top-chrome': topChrome,
                        '--admin-bottom-chrome': bottomChrome,
                    } as React.CSSProperties
                }
            >
            <AdminBrandBackground />
            <AdminParticlesLayer checkBusyRoutes />
            <EnvironmentRibbon />
            {/* New visits open at the top; Back/Forward restore the position saved for that
                history entry. Same-page search-param changes opt out via preventScrollReset. */}
            <ScrollRestoration />
            <ScrollToTopOnNavigate />
            <div className="flex-1 flex min-h-0 relative">
                {/* Sidebar - Desktop Only (≥ lg) */}
                <AdminSidebar
                    isCollapsed={isCollapsed}
                    onToggleCollapse={() => setSidebarCollapsed(!isCollapsed)}
                    onOpenSearch={() => {
                        if (useUIStore.getState().overlayCount === 0) {
                            setQuickSearchOpen(true);
                        }
                    }}
                    onOpenSwitcher={() => setSwitcherOpen(true)}
                    onOpenProfile={() => setShowProfilePopup(true)}
                    sections={visibleSections}
                    searchTriggerRef={searchTriggerRef}
                />

                {/* Main Content */}
                <div className={clsx(
                    "flex-1 flex flex-col min-h-screen motion-safe:transition-all motion-safe:duration-300 min-w-0",
                    isCollapsed ? "lg:ml-[100px]" : "lg:ml-[260px]"
                )}>
                    {/* Topbar - Mobile / Tablet Only (< lg) */}
                    <header
                        ref={mobileHeaderRef}
                        className="sticky top-0 z-30 lg-bar lg-fixed border-x-0 border-t-0 pt-[env(safe-area-inset-top,0px)] lg:hidden rounded-none"
                    >
                        <div className="flex items-center gap-3 px-4 py-3 min-w-0">
                            <Link to="/dashboard" aria-label={SITE_NAME} className="shrink-0 flex items-center">
                                <img
                                    src={brandLogoUrl || logoSrc}
                                    alt="Logo"
                                    className="w-7 h-7 object-contain rounded-md"
                                />
                            </Link>
                            <h1 className="font-bold text-base text-content-primary truncate">
                                {pageTitle}
                            </h1>
                        </div>
                    </header>

                    {/* Page Content Container */}
                    <main className="flex-1 p-4 lg:p-8 relative w-full overflow-x-clip pb-[var(--admin-bottom-chrome)] lg:pb-8">
                        <div className="max-w-7xl mx-auto w-full">
                            <Suspense fallback={<PageLoader />}>
                                <Outlet />
                            </Suspense>
                        </div>
                    </main>

                    {/* Admin Floating Glass Tab Bar (< lg) */}
                    <AdminTabBar />
                </div>

                {/* Quick Search Dialog */}
                <AdminQuickSearch
                    isOpen={quickSearchOpen}
                    onClose={() => setQuickSearchOpen(false)}
                    sections={visibleSections}
                    returnFocusTo={searchTriggerRef}
                />

                {/* Profile Popup (Desktop) */}
                <ProfilePopup
                    isOpen={showProfilePopup}
                    onClose={() => setShowProfilePopup(false)}
                />

                {/* Desktop Tournament Switcher */}
                <TournamentSwitcher
                    isOpen={switcherOpen}
                    onClose={() => setSwitcherOpen(false)}
                />

                {/* Guided Tour Welcome Card & Active Overlay */}
                {guidedToursEnabled && (
                    <>
                        <TourWelcomeCard />
                        <TourOverlay />
                    </>
                )}
            </div>
        </div>
        </TourProvider>
    );
};
