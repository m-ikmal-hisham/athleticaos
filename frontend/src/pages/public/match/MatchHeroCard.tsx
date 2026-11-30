import { useTranslation } from 'react-i18next';
import {
    Clock,
    MapPin,
    CalendarBlank,
    ArrowsClockwise,
    Trophy
} from '@phosphor-icons/react';
import { PublicMatchDetail, PublicMatchEvent } from '../../../api/public.api';
import { ShareButton } from '@/components/common/ShareButton';
import { WatchLiveLinks } from '@/components/public/WatchLiveLinks';
import { LogoImage } from '@/components/public/LogoImage';
import { formatOfficialRole } from '@/utils/rugbyPositions';
import { formatEnum, formatTeamShortName } from '@/utils/formatters';
import { formatCalendarDate, getDateLocale, formatKickOff } from '@/utils/malaysiaDate';
import { matchText } from './typography';
import { enumLabel } from '@/utils/enumLabel';

interface MatchHeroCardProps {
    match: PublicMatchDetail;
    lastUpdated: Date;
    tournamentName?: string;
}

export const MatchHeroCard = ({ match, lastUpdated, tournamentName }: MatchHeroCardProps) => {
    const { t, i18n } = useTranslation(['match', 'common']);
    const isLive = match.status === 'LIVE' || match.status === 'ONGOING';
    const isCompleted = match.status === 'COMPLETED' || match.status === 'FULL_TIME';

    // Scoresheet-style short names so the list stays readable in half the card width:
    // "MUHAMMAD SHAMSUL BIN AHMAD" -> "M. SHAMSUL", "Danish Khairul Anuar" -> "Danish Khairul".
    const getPlayerShortName = (name?: string) => {
        if (!name?.trim()) return 'Team';
        let parts = name.trim().split(/\s+/);
        const patronymic = parts.findIndex((p, i) => i > 0 && /^(bin|binti|bt|b\.?|a\/l|a\/p)$/i.test(p));
        if (patronymic > 0) parts = parts.slice(0, patronymic);
        if (parts.length > 1 && /^(muhammad|muhamad|mohammad|mohamad|mohamed|mohd|muhd|md)\.?$/i.test(parts[0])) {
            parts = ['M.', ...parts.slice(1)];
        }
        return parts.slice(0, 2).join(' ');
    };

    const summaryEvents = (teamName: string) => (match.events || [])
        .filter(event => event.teamName === teamName && (event.points || 0) > 0)
        .sort((a, b) => (a.minute ?? 0) - (b.minute ?? 0));

    // One line per score:
    // Home: minute, name, points
    // Away: points, name, minute (mirrored and right-aligned)
    const renderEventSummary = (event: PublicMatchEvent, index: number, side: 'home' | 'away' = 'home') => {
        const label = formatEnum(event.eventType);
        if (side === 'away') {
            return (
                <div
                    key={`${event.eventType}-${event.minute}-${index}`}
                    className={`flex items-center gap-2 ${matchText.body}`}
                    title={`${event.minute ?? 0}' ${event.playerName ?? ''} · ${label}`}
                >
                    <span className="shrink-0 tabular-nums font-bold text-slate-500 dark:text-slate-400">+{event.points ?? 0}</span>
                    <span className="flex-1 min-w-0 truncate text-right font-semibold text-slate-700 dark:text-slate-200">
                        {getPlayerShortName(event.playerName)}
                    </span>
                    <span className="shrink-0 w-7 text-left tabular-nums font-semibold text-slate-400">{event.minute ?? 0}'</span>
                </div>
            );
        }
        return (
            <div
                key={`${event.eventType}-${event.minute}-${index}`}
                className={`flex items-center gap-2 ${matchText.body}`}
                title={`${event.minute ?? 0}' ${event.playerName ?? ''} · ${label}`}
            >
                <span className="shrink-0 w-7 text-right tabular-nums font-semibold text-slate-400">{event.minute ?? 0}'</span>
                <span className="flex-1 min-w-0 truncate font-semibold text-slate-700 dark:text-slate-200">
                    {getPlayerShortName(event.playerName)}
                </span>
                <span className="shrink-0 tabular-nums font-bold text-slate-500 dark:text-slate-400">+{event.points ?? 0}</span>
            </div>
        );
    };

    const homeSummary = summaryEvents(match.homeTeamName);
    const awaySummary = summaryEvents(match.awayTeamName);

    const renderTieBreakHeroNote = () => {
        if (!match.decidedBy) return null;
        if (match.decidedBy === 'JOINT_WINNERS') return t('match:tieBreak.jointWinners');
        const winnerName = match.winnerTeamId === match.homeTeamId
            ? match.homeTeamName
            : match.winnerTeamId === match.awayTeamId
                ? match.awayTeamName
                : null;

        if (match.decidedBy === 'FIRST_TRY' && winnerName) {
            return t('match:tieBreak.heroFirstTry', { winner: winnerName });
        }
        if (match.decidedBy === 'EXTRA_TIME') {
            return t('match:tieBreak.heroExtraTime');
        }
        if (match.decidedBy === 'DROP_KICKS' && winnerName) {
            // "Kedah win 2 to 1": the winner's tally first, whichever side they were on.
            const homeWon = match.winnerTeamId === match.homeTeamId;
            const home = match.dropKicksHome ?? 0;
            const away = match.dropKicksAway ?? 0;
            return t('match:tieBreak.heroDropKicks', {
                winner: winnerName,
                homeKicks: homeWon ? home : away,
                awayKicks: homeWon ? away : home
            });
        }
        if (match.decidedBy === 'COIN_TOSS' && winnerName) {
            return t('match:tieBreak.heroCoinToss', { winner: winnerName });
        }
        return null;
    };

    // withVenue: the phone footer already lists the venue on its own line, so it passes false.
    const formatMatchCode = (code?: string, withVenue = true) => {
        if (match.matchNumber) {
            const matchStr = t('match:hero.match', { number: match.matchNumber });
            if (withVenue && match.hasMultipleVenues && match.venue?.trim()) {
                return `${matchStr} · ${match.venue.trim()}`;
            }
            return matchStr;
        }
        if (!code) return null;
        if (code.length < 10) return code;
        const matchNumber = code.match(/-M(\d+)$/);
        if (matchNumber) {
            const matchStr = t('match:hero.match', { number: matchNumber[1] });
            if (withVenue && match.hasMultipleVenues && match.venue?.trim()) {
                return `${matchStr} · ${match.venue.trim()}`;
            }
            return matchStr;
        }
        return null;
    };

    return (
        <div
            className={`
                relative overflow-hidden rounded-3xl 
                bg-white/70 dark:bg-slate-900/60 
                backdrop-blur-2xl 
                border-slate-200/50 dark:border-slate-700/50
                shadow-2xl dark:shadow-black/40
                p-4 sm:p-6 md:px-8 md:py-6
                border-t border-l
                transition-all duration-300
                border-[color:var(--brand-primary,hsl(var(--border)))]
                ${match.organiserBranding?.primaryColor ? 'border-[3px]' : 'border'}
            `}
        >
            {/* Background Glows */}
            <div className="absolute top-0 left-0 w-full h-full overflow-hidden pointer-events-none rounded-3xl">
                {/* Home Team Glow (Left) */}
                <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[140%] bg-blue-500/10 dark:bg-blue-600/10 blur-[80px] rounded-full mix-blend-multiply dark:mix-blend-screen" />
                {/* Away Team Glow (Right) */}
                <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[140%] bg-red-500/10 dark:bg-red-600/10 blur-[80px] rounded-full mix-blend-multiply dark:mix-blend-screen" />

                {/* Organiser Branding Tint */}
                {match.organiserBranding?.primaryColor && (
                    <div className="absolute inset-0 opacity-[0.03] bg-[color:var(--brand-primary)]" />
                )}
            </div>

            <div className="relative z-10 space-y-4 md:space-y-6">
                {/* Competition Badge & Status Row */}
                <div className="flex items-center justify-between gap-2 md:gap-4">
                    <div className="flex items-center gap-2 md:gap-3 min-w-0">
                        <div className="px-2.5 md:px-3 py-1 md:py-1.5 rounded-full bg-slate-100/80 dark:bg-white/5 border border-slate-200 dark:border-white/10 backdrop-blur-md flex items-center gap-1.5 md:gap-2 min-w-0">
                            <Trophy className="w-4 h-4 shrink-0" />
                            <span className={`${matchText.chip} text-slate-700 dark:text-slate-200 truncate`}>
                                {tournamentName || t('match:hero.tournamentMatch')}
                            </span>
                        </div>

                        {/* Match Code / Round Badge */}
                        {(match.stage || match.code) && (
                            <div className={`hidden md:flex min-w-0 px-3 py-1.5 rounded-full bg-slate-100/50 dark:bg-white/5 border border-slate-200/50 dark:border-white/5 backdrop-blur-sm ${matchText.chip} normal-case tracking-normal font-medium text-slate-500 dark:text-slate-400`}>
                                <span className="truncate">
                                {[
                                    match.stage ? enumLabel(t, 'stage', match.stage) : null,
                                    match.round ? enumLabel(t, 'stage', match.round) : null,
                                    formatMatchCode(match.code)
                                ].filter(Boolean).join(' • ')}
                                </span>
                            </div>
                        )}
                    </div>

                    {/* Status Pill */}
                    <div className="flex items-center gap-3 shrink-0">
                        {isLive && (
                            <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-crimson text-white text-xs font-bold uppercase tracking-wider whitespace-nowrap shadow-sm">
                                <span className="w-1.5 h-1.5 rounded-full bg-white animate-pulse" />
                                {t('common:status.live')}
                            </div>
                        )}
                        {isCompleted && (
                            <div className="inline-flex items-center gap-2 px-3 md:px-4 py-1 md:py-1.5 rounded-full bg-slate-100 dark:bg-white/10 text-slate-600 dark:text-slate-400 text-[11px] md:text-xs font-bold uppercase tracking-wide whitespace-nowrap border border-slate-200 dark:border-white/10">
                                {t('common:status.fullTime')}
                            </div>
                        )}
                        {!isLive && !isCompleted && (
                            <div className="inline-flex items-center gap-1.5 md:gap-2 px-3 md:px-4 py-1 md:py-1.5 rounded-full bg-blue-500/10 dark:bg-blue-500/20 text-navy dark:text-navy-tint text-[11px] md:text-xs font-bold uppercase tracking-wide whitespace-nowrap border border-blue-500/20">
                                <CalendarBlank className="w-4 h-4" />
                                {t('common:status.scheduled')}
                            </div>
                        )}

                        {/* Last Updated (Live only) */}
                        {isLive && (
                            <div className="hidden md:flex items-center gap-1.5 text-xs font-medium text-slate-400 bg-white/50 dark:bg-black/20 px-2 py-1 rounded-md">
                                <ArrowsClockwise className="w-3 h-3 animate-spin-slow" weight="bold" />
                                <span>{lastUpdated.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
                            </div>
                        )}
                    </div>
                </div>

                {/* Score Section */}
                <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-2 md:gap-8">
                    {/* Home Team */}
                    <div className="flex flex-col items-center md:items-end text-center md:text-right space-y-1.5 md:space-y-2 group min-w-0">
                        {/* Logo: one element, sized per breakpoint */}
                        <div className="w-14 h-14 md:w-20 md:h-20 flex items-center justify-center transform group-hover:scale-105 transition-transform duration-300">
                            <LogoImage
                                src={match.homeTeamLogoUrl}
                                name={match.homeTeamName}
                                size="xl"
                                priority
                                className="w-full h-full object-contain filter drop-shadow-lg"
                            />
                        </div>

                        <div className="w-full">
                            <h2 className={`${matchText.teamName} text-slate-900 dark:text-white truncate w-full`} title={match.homeTeamName}>
                                {formatTeamShortName(match.homeTeamShortName, match.homeTeamName)}
                            </h2>
                            {match.homeTeamShortName && (
                                <p className={`hidden md:block ${matchText.body} text-slate-500 dark:text-slate-400 font-medium mt-1 truncate`}>
                                    {match.homeTeamName}
                                </p>
                            )}
                        </div>
                        <div className="h-0.5 md:h-1 w-8 md:w-10 bg-navy rounded-full opacity-80" />
                    </div>

                    {/* Score Board */}
                    <div className="flex flex-col items-center gap-2">
                        <div className="relative flex items-center justify-center gap-2 md:gap-6 px-3 py-2 md:px-8 md:py-4 rounded-xl md:rounded-2xl bg-slate-50/50 dark:bg-black/20 border border-slate-200/50 dark:border-white/5 backdrop-blur-md">
                            <div className="text-4xl md:text-6xl font-black text-slate-900 dark:text-white tracking-tighter tabular-nums drop-shadow-sm">
                                {match.homeScore ?? 0}
                            </div>
                            <div className="flex flex-col items-center gap-0.5 md:gap-2">
                                <div className="w-px h-4 md:h-8 bg-slate-300 dark:bg-white/10" />
                                <span className={`${matchText.caption} text-slate-400`}>{t('match:card.versus')}</span>
                                <div className="w-px h-4 md:h-8 bg-slate-300 dark:bg-white/10" />
                            </div>
                            <div className="text-4xl md:text-6xl font-black text-slate-900 dark:text-white tracking-tighter tabular-nums drop-shadow-sm">
                                {match.awayScore ?? 0}
                            </div>
                        </div>
                        {match.decidedBy && renderTieBreakHeroNote() && (
                            <div className="text-xs md:text-sm font-semibold text-slate-700 dark:text-slate-200 bg-slate-100/90 dark:bg-white/10 px-3 py-1 rounded-full border border-slate-200/70 dark:border-white/10 text-center animate-in fade-in">
                                {renderTieBreakHeroNote()}
                            </div>
                        )}
                    </div>

                    {/* Away Team */}
                    <div className="flex flex-col items-center md:items-start text-center md:text-left space-y-1.5 md:space-y-2 group min-w-0">
                        {/* Logo: one element, sized per breakpoint */}
                        <div className="w-14 h-14 md:w-20 md:h-20 flex items-center justify-center transform group-hover:scale-105 transition-transform duration-300">
                            <LogoImage
                                src={match.awayTeamLogoUrl}
                                name={match.awayTeamName}
                                size="xl"
                                priority
                                className="w-full h-full object-contain filter drop-shadow-lg"
                            />
                        </div>

                        <div className="w-full">
                            <h2 className={`${matchText.teamName} text-slate-900 dark:text-white truncate w-full`} title={match.awayTeamName}>
                                {formatTeamShortName(match.awayTeamShortName, match.awayTeamName)}
                            </h2>
                            {match.awayTeamShortName && (
                                <p className={`hidden md:block ${matchText.body} text-slate-500 dark:text-slate-400 font-medium mt-1 truncate`}>
                                    {match.awayTeamName}
                                </p>
                            )}
                        </div>
                        <div className="h-0.5 md:h-1 w-8 md:w-10 bg-red-500 rounded-full opacity-80" />
                    </div>
                </div>

                {/* Scorers: their own row, so a long list never pushes the score out of line */}
                {(homeSummary.length > 0 || awaySummary.length > 0) && (
                    <div className="grid grid-cols-2 gap-2 md:gap-8">
                        <div className="min-w-0 space-y-1 rounded-xl bg-white/45 dark:bg-black/15 border border-slate-200/60 dark:border-white/5 p-2.5 md:p-3 self-start w-full md:max-w-xs justify-self-end">
                            {homeSummary.length > 0 ? (
                                homeSummary.map((e, idx) => renderEventSummary(e, idx, 'home'))
                            ) : (
                                <p className={`${matchText.body} text-slate-400`}>—</p>
                            )}
                        </div>
                        <div className="min-w-0 space-y-1 rounded-xl bg-white/45 dark:bg-black/15 border border-slate-200/60 dark:border-white/5 p-2.5 md:p-3 self-start w-full md:max-w-xs justify-self-start">
                            {awaySummary.length > 0 ? (
                                awaySummary.map((e, idx) => renderEventSummary(e, idx, 'away'))
                            ) : (
                                <p className={`${matchText.body} text-slate-400 text-right`}>—</p>
                            )}
                        </div>
                    </div>
                )}

                {/* Match Officials */}
                {match.officials && match.officials.length > 0 && (
                    <div className="flex justify-center">
                        <div className="max-w-full flex flex-wrap items-center justify-center gap-x-6 gap-y-2 md:gap-y-1.5 px-4 py-2 rounded-2xl bg-slate-50/80 dark:bg-slate-800/50 border border-slate-200/50 dark:border-white/5 backdrop-blur-sm">
                            {match.officials.map((official, idx) => {
                                // Some officials only carry assignedRole (e.g. REFEREE); without it the chip read ": Name".
                                const role = formatOfficialRole(official.officialRoleName || official.assignedRole, t);
                                return (
                                    <div key={idx} className="flex flex-col md:flex-row items-center text-center md:text-left gap-0.5 md:gap-2 min-w-0">
                                        {role && <span className={`${matchText.caption} text-slate-400 shrink-0`}>{role}</span>}
                                        <span className={`${matchText.body} font-semibold text-slate-700 dark:text-slate-300 line-clamp-2 md:truncate break-words`}>{official.officialName}</span>
                                    </div>
                                );
                            })}
                        </div>
                    </div>
                )}

                {/* Streams: the match's own link, or the tournament's when it has none */}
                <WatchLiveLinks
                    links={match.livestreams}
                    title={isCompleted ? t('match:hero.watchReplay') : t('match:hero.watchLive')}
                    className="justify-center"
                />

                {/* Meta Details Footer */}
                <div className="relative flex items-center justify-between gap-2 pt-3 md:pt-4 border-t border-slate-200/50 dark:border-white/5">
                    <div className={`w-full md:w-auto flex flex-col md:flex-row md:flex-wrap items-center justify-center md:justify-start gap-y-1 md:gap-x-6 text-center md:text-left px-12 md:px-0 ${matchText.body} font-medium text-slate-500 dark:text-slate-400 min-w-0`}>
                        {/* Stage and match number: in the top row on desktop, here on phones */}
                        {(match.stage || match.code) && (
                            <div className="md:hidden font-semibold text-slate-600 dark:text-slate-300">
                                {[
                                    match.stage ? enumLabel(t, 'stage', match.stage) : null,
                                    formatMatchCode(match.code, false)
                                ].filter(Boolean).join(' • ')}
                            </div>
                        )}
                        <div className="flex items-center justify-center gap-3 md:contents">
                            <div className="flex items-center gap-1.5">
                                <CalendarBlank className="w-4 h-4 md:w-4 md:h-4 text-navy dark:text-navy-tint shrink-0" />
                                <span>{formatCalendarDate(match.matchDate, 'EEE, d MMM', { locale: getDateLocale(i18n.language) })}</span>
                            </div>
                            <div className="flex items-center gap-2">
                                <Clock className="w-4 h-4 md:w-4 md:h-4 text-navy dark:text-navy-tint shrink-0" />
                                <span>{formatKickOff(match.matchTime, i18n.language)}</span>
                            </div>
                        </div>
                        {match.venue && (
                            <div className="flex items-center justify-center gap-2 min-w-0">
                                <MapPin className="w-4 h-4 md:w-4 md:h-4 text-crimson dark:text-crimson-tint shrink-0" />
                                <span className="break-words md:truncate">{match.venue}</span>
                            </div>
                        )}
                    </div>

                    {/* Share Action */}
                    <div className="absolute right-0 top-1/2 -translate-y-1/2 md:static md:translate-y-0 shrink-0">
                        <ShareButton
                            title={t('match:hero.shareTitle', { home: match.homeTeamName, away: match.awayTeamName })}
                            text={t('match:hero.shareText', { home: match.homeTeamName, away: match.awayTeamName })}
                            url={window.location.href}
                            variant="ghost"
                            className="min-h-[44px] min-w-[44px] flex items-center justify-center text-slate-500 hover:text-navy dark:hover:text-navy-tint dark:text-slate-400"
                        />
                    </div>
                </div>
            </div>
        </div>
    );
};

