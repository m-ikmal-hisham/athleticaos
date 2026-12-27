import { Link, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { CaretRight } from '@phosphor-icons/react';
import { clsx } from 'clsx';
import { TournamentLogo } from '@/components/common/TournamentLogo';
import { useSpotlightTournament } from '@/hooks/useSpotlightTournament';
import { useUIStore } from '@/store/ui.store';
import { PublicTournamentSummary } from '@/api/public.api';

/**
 * Returns true only when the public spotlight tournament is LIVE,
 * not on a match route, and no sheet or modal is open.
 */
export function useIsPublicAccessoryLive(): boolean {
    const { tournament } = useSpotlightTournament({ isAdmin: false });
    const overlayCount = useUIStore((s) => s.overlayCount);
    const location = useLocation();
    const isMatches = location.pathname.startsWith('/matches/');
    return Boolean(tournament?.live && overlayCount === 0 && !isMatches);
}

interface PublicNowAccessoryProps {
    tournament?: PublicTournamentSummary | null;
    className?: string;
    /** When several tournaments are live, the pill opens this list instead of linking to one of them. */
    onShowAllLive?: () => void;
}

/**
 * Live tournament accessory floating capsule.
 * Height 52px, glass material (§4), z-index pill 35.
 * Shown only when the picked public tournament is LIVE,
 * hidden on /matches/* and while any sheet/modal is open.
 * One live tournament: a link to it. Several (e.g. three on one Saturday): a button that opens
 * the list of all of them — the list itself lives in the tab bar, because opening a sheet hides this pill.
 */
export function PublicNowAccessory({ tournament: propTournament, className, onShowAllLive }: PublicNowAccessoryProps) {
    const { t } = useTranslation();
    const { tournament: hookTournament, liveTournaments } = useSpotlightTournament({ isAdmin: false });
    const tournament = propTournament !== undefined ? propTournament : hookTournament;
    const isLive = useIsPublicAccessoryLive();

    if (!isLive || !tournament) {
        return null;
    }

    const tournamentPath = `/tournaments/${tournament.slug || tournament.id}`;
    const othersLive = onShowAllLive ? Math.max(0, liveTournaments.length - 1) : 0;

    const pillClass = clsx(
        'lg-float lg-fixed z-[35] flex items-center justify-between w-full h-[52px] px-3 rounded-full',
        'text-content-primary no-underline outline-none text-left',
        'focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint',
        'active:scale-[0.98] motion-safe:transition-transform motion-safe:duration-150 motion-safe:animate-fade-in',
        className
    );

    const content = (
        <>
            {/* Left: Logo + Name */}
            <div className="flex items-center gap-3 min-w-0 pr-2">
                <div className="w-8 h-8 rounded-full overflow-hidden shrink-0 bg-surface-sunken flex items-center justify-center">
                    <TournamentLogo
                        tournamentId={tournament.id}
                        logoUrl={tournament.logoUrl || tournament.organiserBranding?.logoUrl}
                        round
                        className="w-full h-full"
                    />
                </div>
                <div className="min-w-0">
                    <span className="block text-sm font-semibold truncate leading-tight text-black dark:text-white">
                        {tournament.name}
                    </span>
                    {othersLive > 0 ? (
                        <span className="block text-xs font-semibold text-navy dark:text-navy-tint truncate leading-tight">
                            {t('accessory.moreLive', { count: othersLive })}
                        </span>
                    ) : (
                        tournament.organiserName && (
                            <span className="block text-xs text-content-secondary truncate leading-tight">
                                {tournament.organiserName}
                            </span>
                        )
                    )}
                </div>
            </div>

            {/* Right: Crimson LIVE dot with pulse + chevron */}
            <div className="flex items-center gap-2 shrink-0">
                <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-crimson text-white text-xs font-bold uppercase tracking-wider shadow-sm select-none">
                    <span className="w-1.5 h-1.5 rounded-full bg-white animate-pulse" aria-hidden="true" />
                    {t('status.live')}
                </span>
                <CaretRight size={18} weight="bold" className="text-black/60 dark:text-white/60" aria-hidden="true" />
            </div>
        </>
    );

    if (othersLive > 0) {
        return (
            <button
                type="button"
                onClick={onShowAllLive}
                aria-haspopup="dialog"
                aria-label={t('accessory.showAllLive', { count: liveTournaments.length })}
                className={pillClass}
            >
                {content}
            </button>
        );
    }

    return (
        <Link to={tournamentPath} aria-label={t('accessory.liveNow', { name: tournament.name })} className={pillClass}>
            {content}
        </Link>
    );
}
