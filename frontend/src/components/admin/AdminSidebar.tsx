import { useMemo } from 'react';
import { Link, useLocation } from 'react-router-dom';
import {
    CaretDown,
    CaretLeft,
    CaretRight,
    CaretUpDown,
    MagnifyingGlass,
    Trophy,
} from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { useTranslation } from 'react-i18next';
import { useAuthStore } from '@/store/auth.store';
import { useBrandingStore } from '@/store/branding.store';
import { useEffectiveTheme } from '@/hooks/useEffectiveTheme';
import { useSpotlightTournament } from '@/hooks/useSpotlightTournament';
import { ThemeToggle } from '@/components/ThemeToggle';
import { TournamentLogo } from '@/components/common/TournamentLogo';
import { AdminNavItem, AdminNavSection } from '@/config/adminNav';
import { SITE_NAME, PRODUCT_NAME, SPORT_NAME } from '@/config/site';
import { TOUR_ANCHORS } from '@/config/tourAnchors';
import { formatRoleName, getPrimaryRole } from '@/utils/stringUtils';

export type SidebarBadge = 'live' | number;

export interface RenderedAdminNavItem extends AdminNavItem {
    badge?: SidebarBadge;
}

export interface AdminSidebarProps {
    isCollapsed: boolean;
    onToggleCollapse: () => void;
    onOpenSearch: () => void;
    onOpenSwitcher: () => void;
    onOpenProfile: () => void;
    sections: AdminNavSection[];
    searchTriggerRef?: React.RefObject<HTMLButtonElement>;
}

function getShortcutHint(): string {
    if (typeof navigator === 'undefined') return 'Ctrl K';
    const platform = navigator.platform || navigator.userAgent || '';
    return /Mac|iPhone|iPad|iPod/i.test(platform) ? '⌘K' : 'Ctrl K';
}

export function AdminNavBadge({
    badge,
    isCollapsed,
}: {
    badge: SidebarBadge;
    isCollapsed: boolean;
}) {
    if (isCollapsed) {
        if (badge === 'live') {
            return (
                <>
                    <span
                        className="absolute -top-0.5 -right-0.5 w-2 h-2 rounded-full bg-crimson ring-2 ring-white dark:ring-deep-navy motion-safe:animate-pulse"
                        aria-hidden="true"
                    />
                    <span className="sr-only">Live</span>
                </>
            );
        }

        return (
            <>
                <span
                    className="absolute -top-0.5 -right-0.5 w-2 h-2 rounded-full bg-navy dark:bg-navy-tint ring-2 ring-white dark:ring-deep-navy"
                    aria-hidden="true"
                />
                <span className="sr-only">{badge}</span>
            </>
        );
    }

    if (badge === 'live') {
        return (
            <span className="ml-auto inline-flex items-center shrink-0">
                <span
                    className="w-2 h-2 rounded-full bg-crimson motion-safe:animate-pulse"
                    aria-hidden="true"
                />
                <span className="sr-only">Live</span>
            </span>
        );
    }

    return (
        <span className="ml-auto inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full text-xs font-semibold tabular-nums shrink-0 bg-navy/10 text-navy dark:bg-white/15 dark:text-white">
            {badge}
        </span>
    );
}

export function AdminSidebar({
    isCollapsed,
    onToggleCollapse,
    onOpenSearch,
    onOpenSwitcher,
    onOpenProfile,
    sections,
    searchTriggerRef,
}: AdminSidebarProps) {
    const { i18n } = useTranslation();
    const t = i18n.getFixedT('en', 'admin');
    const location = useLocation();
    const { user } = useAuthStore();
    const { logoUrl: brandLogoUrl } = useBrandingStore();
    const effectiveTheme = useEffectiveTheme();
    const { tournament: spotlightTournament } = useSpotlightTournament({ isAdmin: true });

    const logoSrc =
        effectiveTheme === 'dark'
            ? '/athleticaos-logo-dark-x2.png'
            : '/athleticaos-logo-primary-x2.png';

    const shortcutHint = useMemo(() => getShortcutHint(), []);

    const primaryRole = getPrimaryRole(user?.roles);
    const roleLabel = primaryRole ? formatRoleName(primaryRole) : 'Member';

    const renderedSections = useMemo(
        () =>
            sections.map((section) => ({
                ...section,
                items: section.items.map<RenderedAdminNavItem>((item) => ({
                    ...item,
                    badge:
                        item.key === 'matches' && spotlightTournament?.live
                            ? 'live'
                            : undefined,
                })),
            })),
        [sections, spotlightTournament?.live]
    );

    return (
        <aside
            data-tour={TOUR_ANCHORS.sidebar}
            className={clsx(
                'hidden lg:flex fixed z-50 motion-safe:transition-all motion-safe:duration-300',
                isCollapsed ? 'w-20' : 'w-60',
                'p-0 flex-col',
                'top-4 bottom-4 left-4 rounded-[24px]'
            )}
        >
            {/* Collapse Toggle Button — straddles right edge of sidebar */}
            <button
                type="button"
                data-tour={TOUR_ANCHORS.collapse}
                onClick={onToggleCollapse}
                aria-label={isCollapsed ? 'Expand sidebar' : 'Collapse sidebar'}
                className="absolute -right-3 top-8 z-50 flex w-7 h-7 bg-white/90 dark:bg-deep-navy/90 backdrop-blur-sm rounded-full shadow-glass-sm items-center justify-center border border-black/10 dark:border-white/15 text-content-secondary [@media(hover:hover)]:hover:text-content-primary [@media(hover:hover)]:hover:bg-white dark:[@media(hover:hover)]:hover:bg-deep-navy transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint"
            >
                {isCollapsed ? (
                    <CaretRight className="w-4 h-4" />
                ) : (
                    <CaretLeft className="w-4 h-4" />
                )}
            </button>

            <div className="admin-sidebar-glass relative flex flex-col h-full overflow-hidden rounded-[24px]">
                {/* Logo & Header */}
                <div
                    className={clsx(
                        'flex items-center motion-safe:transition-all motion-safe:duration-300',
                        isCollapsed
                            ? 'justify-center px-0 pt-7 pb-3'
                            : 'px-6 pt-6 pb-3 justify-between'
                    )}
                >
                    <Link
                        to="/dashboard"
                        title={SITE_NAME}
                        aria-label={`${SITE_NAME} Manager`}
                        className={clsx(
                            'flex items-center group min-w-0',
                            isCollapsed ? 'gap-0' : 'gap-3'
                        )}
                    >
                        <div className="relative shrink-0">
                            {brandLogoUrl ? (
                                <img
                                    src={brandLogoUrl}
                                    alt="Logo"
                                    className={clsx(
                                        'rounded-xl object-contain bg-white/10 shadow-sm motion-safe:transition-all motion-safe:duration-300',
                                        isCollapsed ? 'w-8 h-8' : 'w-10 h-10'
                                    )}
                                    onError={(e) => {
                                        e.currentTarget.src = logoSrc;
                                        e.currentTarget.className = clsx(
                                            'object-contain motion-safe:transition-all motion-safe:duration-300',
                                            isCollapsed ? 'w-8 h-8' : 'w-10 h-10'
                                        );
                                        const fallbackA = e.currentTarget.nextElementSibling;
                                        if (fallbackA) fallbackA.classList.add('hidden');
                                    }}
                                />
                            ) : (
                                <img
                                    src={logoSrc}
                                    alt="Logo"
                                    className={clsx(
                                        'object-contain motion-safe:transition-all motion-safe:duration-300',
                                        isCollapsed ? 'w-8 h-8' : 'w-10 h-10'
                                    )}
                                />
                            )}
                        </div>
                        <div
                            className={clsx(
                                'flex flex-col overflow-hidden motion-safe:transition-all motion-safe:duration-300',
                                isCollapsed ? 'w-0 opacity-0' : 'w-auto opacity-100'
                            )}
                        >
                            <span className="font-bold text-lg text-content-primary tracking-tight leading-none [@media(hover:hover)]:group-hover:text-brand-text transition-colors whitespace-nowrap">
                                {PRODUCT_NAME}
                            </span>
                            <span className="text-xs uppercase tracking-wider text-content-tertiary font-semibold mt-0.5 whitespace-nowrap">
                                {SPORT_NAME} Manager
                            </span>
                        </div>
                    </Link>
                </div>

                {/* Quick Search Trigger */}
                <div className={clsx('px-3 mb-2', isCollapsed && 'px-2')}>
                    <button
                        ref={searchTriggerRef}
                        type="button"
                        data-tour={TOUR_ANCHORS.search}
                        onClick={onOpenSearch}
                        aria-label={`Quick search (${shortcutHint})`}
                        title={isCollapsed ? `Quick search (${shortcutHint})` : undefined}
                        className={clsx(
                            'w-full flex items-center rounded-xl bg-black/4 dark:bg-white/6 border border-black/10 dark:border-white/12 text-content-secondary transition-colors duration-150 group relative focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                            '[@media(hover:hover)]:hover:bg-black/8 dark:[@media(hover:hover)]:hover:bg-white/10 [@media(hover:hover)]:hover:text-content-primary',
                            isCollapsed ? 'justify-center p-2.5' : 'justify-between px-3 py-2 gap-2'
                        )}
                    >
                        <span className="flex items-center gap-2 min-w-0">
                            <MagnifyingGlass className="w-4 h-4 shrink-0" aria-hidden="true" />
                            {!isCollapsed && (
                                <span className="text-xs font-medium truncate">
                                    Quick search
                                </span>
                            )}
                        </span>
                        {!isCollapsed && (
                            <kbd className="text-xs font-medium text-content-tertiary bg-white/70 dark:bg-white/10 border border-black/10 dark:border-white/12 rounded-md px-1.5 py-0.5 leading-none shrink-0">
                                {shortcutHint}
                            </kbd>
                        )}
                    </button>
                </div>

                {/* Tournament Chip (Desktop Only) */}
                <div className={clsx('px-3 mb-2', isCollapsed && 'px-2')}>
                    <button
                        type="button"
                        data-tour={TOUR_ANCHORS.switcher}
                        onClick={onOpenSwitcher}
                        title={spotlightTournament?.name || t('switcher.selectTournament')}
                        aria-label={t('accessory.openSwitcher')}
                        className={clsx(
                            'w-full flex items-center rounded-xl bg-black/4 dark:bg-white/6 [@media(hover:hover)]:hover:bg-black/8 dark:[@media(hover:hover)]:hover:bg-white/10 border border-black/10 dark:border-white/12 transition-colors duration-150 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                            isCollapsed ? 'justify-center p-2' : 'justify-between p-2.5 gap-2'
                        )}
                    >
                        <div className="flex items-center gap-2.5 min-w-0">
                            <div className="w-6 h-6 rounded-lg bg-surface-sunken flex items-center justify-center shrink-0 border border-line-subtle overflow-hidden">
                                {spotlightTournament &&
                                (spotlightTournament.logoUrl ||
                                    spotlightTournament.organiserBranding?.logoUrl) ? (
                                    <TournamentLogo
                                        tournamentId={spotlightTournament.id}
                                        logoUrl={
                                            spotlightTournament.logoUrl ||
                                            spotlightTournament.organiserBranding?.logoUrl
                                        }
                                        className="w-full h-full object-contain"
                                    />
                                ) : (
                                    <Trophy size={14} className="text-content-secondary" />
                                )}
                            </div>
                            {!isCollapsed && (
                                <div className="min-w-0 flex-1">
                                    <span className="block text-xs font-semibold text-content-primary truncate leading-tight">
                                        {spotlightTournament
                                            ? spotlightTournament.name
                                            : t('switcher.selectTournament')}
                                    </span>
                                    {spotlightTournament?.live && (
                                        <span className="inline-flex items-center gap-1 text-xs font-bold uppercase tracking-wider text-crimson dark:text-crimson-tint">
                                            <span className="w-1.5 h-1.5 rounded-full bg-crimson motion-safe:animate-pulse" />
                                            Live
                                        </span>
                                    )}
                                </div>
                            )}
                        </div>
                        {!isCollapsed && (
                            <CaretUpDown
                                size={14}
                                weight="bold"
                                className="text-content-tertiary shrink-0"
                            />
                        )}
                    </button>
                </div>

                {/* Navigation */}
                <nav aria-label="Admin navigation" className="flex-1 overflow-y-auto px-3 py-2 custom-scrollbar">
                    {renderedSections.map((section, sectionIndex) => (
                        <div
                            key={section.title || sectionIndex}
                            className={clsx('mb-6', isCollapsed && 'mb-4')}
                        >
                            {section.title && !isCollapsed && (
                                <h3 className="px-3 text-xs font-semibold text-content-tertiary uppercase tracking-wider mb-2">
                                    {section.title}
                                </h3>
                            )}
                            <ul className="space-y-0.5">
                                {section.items.map((item) => {
                                    const isActive =
                                        item.path === '/dashboard'
                                            ? location.pathname === '/dashboard'
                                            : location.pathname === item.path ||
                                              location.pathname.startsWith(item.path + '/');

                                    const collapsedTitle =
                                        item.badge === 'live'
                                            ? `${item.label} (Live)`
                                            : typeof item.badge === 'number'
                                              ? `${item.label} (${item.badge})`
                                              : item.label;

                                    return (
                                        <li key={item.path}>
                                            <Link
                                                to={item.path}
                                                data-tour={TOUR_ANCHORS.nav(item.key)}
                                                aria-current={isActive ? 'page' : undefined}
                                                title={isCollapsed ? collapsedTitle : undefined}
                                                className={clsx(
                                                    'flex items-center gap-3 rounded-xl transition-colors duration-150 group relative focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                                                    isCollapsed
                                                        ? 'justify-center py-2.5 px-2'
                                                        : 'px-3 py-2 mx-0',
                                                    isActive
                                                        ? 'admin-nav-active font-semibold'
                                                        : 'border border-transparent text-sm font-medium text-content-secondary [@media(hover:hover)]:hover:bg-black/4 dark:[@media(hover:hover)]:hover:bg-white/6 [@media(hover:hover)]:hover:text-content-primary'
                                                )}
                                            >
                                                <span
                                                    className={clsx(
                                                        'relative shrink-0',
                                                        isActive
                                                            ? 'text-navy dark:text-white'
                                                            : 'text-current'
                                                    )}
                                                >
                                                    {isActive ? item.iconFilled : item.icon}
                                                    {isCollapsed && item.badge !== undefined && (
                                                        <AdminNavBadge
                                                            badge={item.badge}
                                                            isCollapsed={true}
                                                        />
                                                    )}
                                                </span>

                                                {!isCollapsed && (
                                                    <span className="text-sm tracking-tight truncate">
                                                        {item.label}
                                                    </span>
                                                )}

                                                {!isCollapsed && item.badge !== undefined && (
                                                    <AdminNavBadge
                                                        badge={item.badge}
                                                        isCollapsed={false}
                                                    />
                                                )}
                                            </Link>
                                        </li>
                                    );
                                })}
                            </ul>
                            {isCollapsed && sectionIndex < renderedSections.length - 1 && (
                                <div className="mx-2 my-2 border-b border-black/10 dark:border-white/12" />
                            )}
                        </div>
                    ))}
                </nav>

                {/* Bottom Section: Theme + Profile */}
                <div
                    className={clsx(
                        'm-3 mt-0 bg-black/4 dark:bg-white/6 rounded-2xl border border-black/10 dark:border-white/12 transition-colors duration-150',
                        isCollapsed ? 'p-2' : 'p-3'
                    )}
                >
                    {!isCollapsed && (
                        <div className="text-xs text-content-tertiary px-2 uppercase tracking-wider font-semibold mb-3 flex items-center justify-between">
                            <span>System</span>
                            <div
                                data-tour={TOUR_ANCHORS.theme}
                                className="flex gap-2"
                            >
                                <ThemeToggle />
                            </div>
                        </div>
                    )}

                    {isCollapsed && (
                        <div
                            data-tour={TOUR_ANCHORS.theme}
                            className="flex justify-center mb-2"
                        >
                            <ThemeToggle orientation="vertical" />
                        </div>
                    )}

                    {/* Profile Block */}
                    <button
                        type="button"
                        data-tour={TOUR_ANCHORS.userCard}
                        onClick={onOpenProfile}
                        className={clsx(
                            'w-full flex items-center rounded-xl transition-colors duration-150 border border-transparent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
                            '[@media(hover:hover)]:hover:bg-black/4 dark:[@media(hover:hover)]:hover:bg-white/6 [@media(hover:hover)]:hover:border-black/10 dark:[@media(hover:hover)]:hover:border-white/12',
                            isCollapsed ? 'justify-center p-1' : 'gap-3 p-2'
                        )}
                    >
                        <div className="w-8 h-8 rounded-full bg-navy flex items-center justify-center shadow-inner ring-2 ring-white/10 shrink-0">
                            <span className="font-bold text-white text-xs">
                                {user?.firstName?.[0]}
                                {user?.lastName?.[0]}
                            </span>
                        </div>
                        {!isCollapsed && (
                            <>
                                <div className="flex-1 text-left overflow-hidden">
                                    <p className="text-xs font-semibold text-content-primary truncate leading-tight">
                                        {user?.firstName} {user?.lastName}
                                    </p>
                                    <p className="text-xs text-content-secondary truncate">
                                        {roleLabel}
                                    </p>
                                </div>
                                <CaretDown
                                    className="w-3 h-3 text-content-tertiary shrink-0"
                                    weight="bold"
                                />
                            </>
                        )}
                    </button>
                    {!isCollapsed && import.meta.env.VITE_ENV !== 'production' && (
                        <p className="mt-2 text-xs text-content-tertiary font-mono text-center">
                            v{import.meta.env.VITE_GIT_SHA || 'dev'}
                        </p>
                    )}
                </div>
            </div>
        </aside>
    );
}
