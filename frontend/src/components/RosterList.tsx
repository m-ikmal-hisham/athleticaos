import type { ChangeEvent } from 'react';
import { useTranslation } from 'react-i18next';
import type { Player } from '../types';
import { useIsCompactViewport } from '@/hooks/useIsCompactViewport';
import { RecordCard, RecordCardList } from '@/components/RecordCard';

type RosterPlayer = Player & {
    playerId?: string;
    position?: string;
    jerseyNumber?: number | string | null;
};

interface RosterListProps {
    players: Player[];
    onPlayerClick?: (playerId: string) => void;
    getPlayerHref?: (playerId: string) => string;
    loading?: boolean;
    showStats?: boolean;
    showCheckboxes?: boolean;
    selectedIds?: string[];
    onSelectionChange?: (selectedIds: string[]) => void;
    localized?: boolean;
}

export const RosterList = ({
    players,
    onPlayerClick,
    getPlayerHref,
    loading,
    showStats,
    showCheckboxes = false,
    selectedIds = [],
    onSelectionChange,
    localized = false,
}: RosterListProps) => {
    const isCompact = useIsCompactViewport();
    const { t: translatedT, i18n } = useTranslation('profile');
    const t = localized ? translatedT : i18n.getFixedT('en', 'profile');

    if (loading) {
        return <p className="text-muted-foreground">{t('roster.loading')}</p>;
    }

    if (players.length === 0) {
        return <p className="text-muted-foreground">{t('roster.empty')}</p>;
    }

    const rosterPlayers = players as RosterPlayer[];
    const getPlayerId = (player: RosterPlayer) => String(player.id || player.playerId);

    const allPlayerIds = rosterPlayers.map(getPlayerId);
    const isAllSelected = rosterPlayers.length > 0 && allPlayerIds.every((id) => selectedIds.includes(id));

    const handleSelectAllChange = (e: ChangeEvent<HTMLInputElement>) => {
        if (e.target.checked) {
            onSelectionChange?.(allPlayerIds);
        } else {
            onSelectionChange?.([]);
        }
    };

    const handleRowSelectChange = (playerId: string, checked: boolean) => {
        if (checked) {
            onSelectionChange?.([...selectedIds, playerId]);
        } else {
            onSelectionChange?.(selectedIds.filter((id) => id !== playerId));
        }
    };

    const renderYellowCards = (count: number) =>
        count > 0 ? (
            <span className="inline-block px-2 py-0.5 text-xs bg-yellow-500/20 text-yellow-500 rounded font-bold border border-yellow-500/30">
                {count}
            </span>
        ) : (
            0
        );

    const renderRedCards = (count: number) =>
        count > 0 ? (
            <span className="inline-block px-2 py-0.5 text-xs bg-red-500/20 text-red-500 rounded font-bold border border-red-500/30">
                {count}
            </span>
        ) : (
            0
        );

    const statLabels = {
        app: t('roster.statShort.app'),
        try: t('roster.statShort.try'),
        con: t('roster.statShort.con'),
        pen: t('roster.statShort.pen'),
        dg: t('roster.statShort.dg'),
        yc: t('roster.statShort.yc'),
        rc: t('roster.statShort.rc'),
    };

    if (isCompact) {
        return (
            <div>
                {showCheckboxes && (
                    <label className="flex items-center gap-3 min-h-[44px] px-3 mb-3 rounded-[14px] bg-surface-card border border-line-subtle cursor-pointer select-none">
                        <input
                            type="checkbox"
                            checked={isAllSelected}
                            onChange={handleSelectAllChange}
                            className="h-5 w-5 rounded border-line-strong bg-surface-page accent-navy dark:accent-navy-tint cursor-pointer"
                        />
                        <span className="text-sm font-medium text-content-primary">
                            Select all ({rosterPlayers.length})
                        </span>
                    </label>
                )}

                <RecordCardList aria-label={t('roster.listLabel')}>
                    {rosterPlayers.map((player, index) => {
                        const stringId = getPlayerId(player);
                        const fullName = `${player.firstName} ${player.lastName}`.trim();
                        const isSelected = selectedIds.includes(stringId);
                        const href = getPlayerHref?.(stringId);
                        const jerseyText =
                            player.jerseyNumber !== undefined &&
                            player.jerseyNumber !== null &&
                            String(player.jerseyNumber).trim() !== ''
                                ? String(player.jerseyNumber)
                                : undefined;

                        const statItems = showStats
                            ? [
                                  { key: 'app', label: statLabels.app, value: player.appearances ?? 0 },
                                  { key: 'try', label: statLabels.try, value: player.tries ?? 0 },
                                  { key: 'con', label: statLabels.con, value: player.conversions ?? 0 },
                                  { key: 'pen', label: statLabels.pen, value: player.penalties ?? 0 },
                                  { key: 'dg', label: statLabels.dg, value: player.dropGoals ?? 0 },
                                  { key: 'yc', label: statLabels.yc, value: renderYellowCards(player.yellowCards ?? 0) },
                                  { key: 'rc', label: statLabels.rc, value: renderRedCards(player.redCards ?? 0) },
                              ]
                            : null;

                        return (
                            <RecordCard
                                key={`${stringId}-${index}`}
                                title={fullName}
                                subtitle={player.position || undefined}
                                to={href}
                                onClick={!href && onPlayerClick ? () => onPlayerClick(stringId) : undefined}
                                leading={
                                    showCheckboxes ? (
                                        <label className="inline-flex items-center justify-center min-w-[44px] min-h-[44px] -ml-2 -mt-2 cursor-pointer">
                                            <input
                                                type="checkbox"
                                                checked={isSelected}
                                                onChange={(e) => handleRowSelectChange(stringId, e.target.checked)}
                                                aria-label={`Select ${fullName}`}
                                                className="h-5 w-5 rounded border-line-strong bg-surface-page accent-navy dark:accent-navy-tint cursor-pointer"
                                            />
                                            <span className="sr-only">Select {fullName}</span>
                                        </label>
                                    ) : undefined
                                }
                                status={
                                    !showStats ? (
                                        <span className={`status-pill status-${player.status?.toLowerCase() || 'active'}`}>
                                            {player.status || 'ACTIVE'}
                                        </span>
                                    ) : undefined
                                }
                                fields={
                                    !showStats
                                        ? [{ label: 'Jersey #', value: jerseyText }]
                                        : undefined
                                }
                                body={
                                    statItems ? (
                                        <dl className="grid grid-cols-4 min-[420px]:grid-cols-7 gap-2 text-center">
                                            {statItems.map((item) => (
                                                <div key={item.key} className="min-w-0">
                                                    <dt className="text-label text-content-tertiary">{item.label}</dt>
                                                    <dd className="mt-0.5 text-sm font-semibold tabular-nums text-content-primary">
                                                        {item.value}
                                                    </dd>
                                                </div>
                                            ))}
                                        </dl>
                                    ) : undefined
                                }
                            />
                        );
                    })}
                </RecordCardList>
            </div>
        );
    }

    return (
        <div className="w-full overflow-x-auto">
            <table className="glass-table">
                <thead>
                    <tr>
                        {showCheckboxes && (
                            <th className="w-10 text-center">
                                <input
                                    type="checkbox"
                                    checked={isAllSelected}
                                    onChange={handleSelectAllChange}
                                    aria-label="Select all"
                                    className="rounded border-border bg-background text-brand-text focus:ring-primary/30 cursor-pointer accent-navy dark:accent-navy-tint"
                                />
                            </th>
                        )}
                        <th>{t('roster.name')}</th>
                        <th>{t('player.position')}</th>
                        {showStats ? (
                            <>
                                <th className="text-center font-bold !px-2">{statLabels.app}</th>
                                <th className="text-center font-bold !px-2">{statLabels.try}</th>
                                <th className="text-center font-bold !px-2">{statLabels.con}</th>
                                <th className="text-center font-bold !px-2">{statLabels.pen}</th>
                                <th className="text-center font-bold !px-2">{statLabels.dg}</th>
                                <th className="text-center font-bold !px-2">{statLabels.yc}</th>
                                <th className="text-center font-bold !px-2">{statLabels.rc}</th>
                            </>
                        ) : (
                            <>
                                <th>Jersey #</th>
                                <th>Status</th>
                            </>
                        )}
                    </tr>
                </thead>
                <tbody>
                    {rosterPlayers.map((player, index) => {
                        const stringId = getPlayerId(player);
                        const fullName = `${player.firstName} ${player.lastName}`.trim();
                        const isSelected = selectedIds.includes(stringId);

                        return (
                            <tr
                                key={`${stringId}-${index}`}
                                onClick={() => onPlayerClick?.(stringId)}
                                className={onPlayerClick ? 'cursor-pointer hover:bg-white/5 transition-colors' : ''}
                            >
                                {showCheckboxes && (
                                    <td className="text-center" onClick={(e) => e.stopPropagation()}>
                                        <input
                                            type="checkbox"
                                            checked={isSelected}
                                            onChange={(e) => handleRowSelectChange(stringId, e.target.checked)}
                                            aria-label={`Select ${fullName}`}
                                            className="rounded border-border bg-background text-brand-text focus:ring-primary/30 cursor-pointer accent-navy dark:accent-navy-tint"
                                        />
                                    </td>
                                )}
                                <td>{player.firstName} {player.lastName}</td>
                                <td>{player.position || '—'}</td>
                                {showStats ? (
                                    <>
                                        <td className="text-center !px-2">{player.appearances ?? 0}</td>
                                        <td className="text-center !px-2">{player.tries ?? 0}</td>
                                        <td className="text-center !px-2">{player.conversions ?? 0}</td>
                                        <td className="text-center !px-2">{player.penalties ?? 0}</td>
                                        <td className="text-center !px-2">{player.dropGoals ?? 0}</td>
                                        <td className="text-center !px-2">{renderYellowCards(player.yellowCards ?? 0)}</td>
                                        <td className="text-center !px-2">{renderRedCards(player.redCards ?? 0)}</td>
                                    </>
                                ) : (
                                    <>
                                        <td>{player.jerseyNumber || '—'}</td>
                                        <td>
                                            <span className={`status-pill status-${player.status?.toLowerCase() || 'active'}`}>
                                                {player.status || 'ACTIVE'}
                                            </span>
                                        </td>
                                    </>
                                )}
                            </tr>
                        );
                    })}
                </tbody>
            </table>
        </div>
    );
};
