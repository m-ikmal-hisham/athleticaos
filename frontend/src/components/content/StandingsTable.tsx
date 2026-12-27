import React, { useMemo, useState } from 'react';
import { StandingsResponse } from '../../types';
import { CaretDown, CaretUp, CaretUpDown } from '@phosphor-icons/react';
import { getImageUrl } from '../../utils/image';
import { Link } from 'react-router-dom';
import { useCollapsibleGroups } from '@/hooks/useCollapsibleGroups';
import { ExpandAllToggle } from '@/components/common/CollapsibleDateGroup';

interface StandingsTableProps {
    standings: StandingsResponse[];
}

type SortField = 'played' | 'won' | 'drawn' | 'lost' | 'pointsFor' | 'pointsAgainst' | 'pointsDiff' | 'bonusPoints' | 'points' | 'teamName';
type SortDirection = 'asc' | 'desc';

const StandingsTable: React.FC<StandingsTableProps> = ({ standings }) => {
    const [sortConfig, setSortConfig] = useState<{ field: SortField; direction: SortDirection }>({
        field: 'points',
        direction: 'desc'
    });

    const handleSort = (field: SortField) => {
        setSortConfig(current => ({
            field,
            direction: current.field === field && current.direction === 'desc' ? 'asc' : 'desc'
        }));
    };

    // Group by Pool Name
    const groupedStandings = useMemo(() => {
        const groups: Record<string, StandingsResponse[]> = {};

        // Sort standings first based on config
        const sortedStandings = [...standings].sort((a, b) => {
            const field = sortConfig.field;
            let comparison = 0;

            if (field === 'teamName') {
                comparison = a.teamName.localeCompare(b.teamName);
            } else {
                const valA = (a[field] ?? 0) as number;
                const valB = (b[field] ?? 0) as number;
                comparison = valA - valB;
            }

            return sortConfig.direction === 'asc' ? comparison : -comparison;
        });

        sortedStandings.forEach(s => {
            const poolName = s.poolName || 'Unassigned';
            if (!groups[poolName]) groups[poolName] = [];
            groups[poolName].push(s);
        });
        return groups;
    }, [standings, sortConfig]);

    const sortedPoolNames = useMemo(() => Object.keys(groupedStandings).sort(), [groupedStandings]);
    // The first pool starts open; the rest fold away so a long list of pools is quick to scan.
    const pools = useCollapsibleGroups(sortedPoolNames, sortedPoolNames[0]);

    const SortIcon = ({ field }: { field: SortField }) => {
        if (sortConfig.field !== field) return <CaretUpDown className="w-3 h-3 opacity-30" weight="bold" />;
        return sortConfig.direction === 'asc' ? <CaretUp className="w-3 h-3 text-navy dark:text-navy-tint" weight="bold" /> : <CaretDown className="w-3 h-3 text-navy dark:text-navy-tint" weight="bold" />;
    };

    const SortableHeader = ({ field, label, align = 'center', hiddenOnMobile = false }: { field: SortField, label: string, align?: 'left' | 'center', hiddenOnMobile?: boolean }) => (
        <th
            className={`px-1.5 sm:px-3 py-3 cursor-pointer hover:bg-slate-200/50 dark:hover:bg-white/5 transition-colors select-none ${align === 'left' ? 'text-left' : 'text-center'} ${hiddenOnMobile ? 'hidden sm:table-cell' : ''}`}
            onClick={() => handleSort(field)}
        >
            <div className={`flex items-center gap-1 ${align === 'center' ? 'justify-center' : ''}`}>
                {label}
                <SortIcon field={field} />
            </div>
        </th>
    );

    if (sortedPoolNames.length === 0) {
        return (
            <div className="text-center py-12 text-content-secondary bg-surface-card rounded-xl border border-dashed border-line-strong">
                No pool standings available.
            </div>
        );
    }

    return (
        <div className="space-y-4 md:space-y-6">
            {sortedPoolNames.length > 1 && (
                <div className="flex justify-end">
                    <ExpandAllToggle allOpen={pools.allOpen} onChange={pools.setAll} noun="pools" />
                </div>
            )}
            {sortedPoolNames.map(poolName => {
                const poolStandings = groupedStandings[poolName];
                const hasBonusPoints = poolStandings.some(s => s.bonusPointsEnabled);
                return (
                    <div key={poolName} className="overflow-hidden bg-surface-card border border-line-subtle rounded-[14px]">
                        {/* Pool header folds the table away, like the match days on the schedule */}
                        <button
                            type="button"
                            onClick={() => pools.toggle(poolName)}
                            aria-expanded={pools.isOpen(poolName)}
                            className={`w-full flex items-center gap-3 px-4 sm:px-6 py-3 sm:py-4 text-left hover:bg-surface-sunken transition-colors ${pools.isOpen(poolName) ? 'border-b border-line-subtle' : ''}`}
                        >
                            <h3 className="flex-1 min-w-0 text-base sm:text-xl font-black text-content-primary uppercase tracking-wider flex items-center gap-2">
                                <span className="truncate">{poolName}</span>
                            </h3>
                            <span className="shrink-0 text-xs font-semibold px-2 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-500 dark:text-slate-400">
                                {poolStandings.length} {poolStandings.length === 1 ? 'team' : 'teams'}
                            </span>
                            <CaretDown
                                className={`shrink-0 w-4 h-4 text-black/60 dark:text-white/60 transition-transform duration-200 ${pools.isOpen(poolName) ? 'rotate-180' : ''}`}
 />
                        </button>
                        <div className="overflow-x-auto" hidden={!pools.isOpen(poolName)}>
                            <table className="w-full text-sm">
                                <thead className="bg-slate-100/50 dark:bg-white/5 text-slate-600 dark:text-slate-400 font-bold uppercase tracking-wider text-xs">
                                    <tr>
                                        <th className="px-2 sm:px-4 py-3 text-left w-8 sm:w-12">Pos</th>
                                        <SortableHeader field="teamName" label="Team" align="left" />
                                        <SortableHeader field="played" label="PLD" />
                                        <SortableHeader field="won" label="W" />
                                        <SortableHeader field="drawn" label="D" hiddenOnMobile />
                                        <SortableHeader field="lost" label="L" hiddenOnMobile />
                                        <SortableHeader field="pointsFor" label="PF" hiddenOnMobile />
                                        <SortableHeader field="pointsAgainst" label="PA" hiddenOnMobile />
                                        <SortableHeader field="pointsDiff" label="+/-" />
                                        {hasBonusPoints && <SortableHeader field="bonusPoints" label="BP" hiddenOnMobile />}
                                        <SortableHeader field="points" label="Pts" />
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-slate-100 dark:divide-white/5">
                                    {poolStandings.map((team, idx) => (
                                        <tr key={team.teamId} className="hover:bg-blue-50/50 dark:hover:bg-blue-900/10 transition-colors group">
                                            <td className="px-2 sm:px-4 py-2.5 sm:py-4 font-mono font-bold text-slate-400 dark:text-slate-500">
                                                {idx + 1}
                                            </td>
                                            <td className="px-1.5 sm:px-3 py-2.5 sm:py-4 max-w-0 w-full">
                                                <Link
                                                    to={`/dashboard/teams/${team.teamId}`}
                                                    className="flex items-center gap-2 sm:gap-4 group/link min-w-0"
                                                >
                                                    {/* Transparent Logo Placeholder */}
                                                    <div className="w-8 h-8 sm:w-12 sm:h-12 flex-shrink-0 flex items-center justify-center">
                                                        {team.teamLogoUrl ? (
                                                            <img
                                                                src={getImageUrl(team.teamLogoUrl)}
                                                                alt={team.teamName}
                                                                className="w-full h-full object-contain filter drop-shadow-md group-hover:scale-110 transition-transform duration-300"
                                                            />
                                                        ) : (
                                                            <div className="w-8 h-8 sm:w-10 sm:h-10 rounded-full bg-slate-100 dark:bg-slate-800 flex items-center justify-center border border-slate-200 dark:border-slate-700">
                                                                <span className="text-sm font-bold text-slate-400">{team.teamName.charAt(0)}</span>
                                                            </div>
                                                        )}
                                                    </div>

                                                    {/* Text Logic: Priority Short Name, Small Full Name */}
                                                    <div className="flex flex-col min-w-0">
                                                        <span className="text-sm sm:text-lg font-black text-slate-800 dark:text-white leading-tight truncate group-hover/link:text-navy dark:group-hover/link:text-navy-tint transition-colors">
                                                            {team.teamShortName || team.teamName}
                                                        </span>
                                                        {team.teamShortName && (
                                                            <span className="text-xs font-medium text-slate-500 dark:text-slate-400 mt-0.5 truncate">
                                                                {team.teamName}
                                                            </span>
                                                        )}
                                                    </div>
                                                </Link>
                                            </td>
                                            <td className="px-1.5 sm:px-3 py-2.5 sm:py-4 text-center text-slate-600 dark:text-slate-400 font-medium">{team.played}</td>
                                            <td className="px-1.5 sm:px-3 py-2.5 sm:py-4 text-center text-slate-600 dark:text-slate-400">{team.won}</td>
                                            <td className="px-3 py-4 text-center hidden sm:table-cell text-slate-600 dark:text-slate-400">{team.drawn}</td>
                                            <td className="px-3 py-4 text-center hidden sm:table-cell text-slate-600 dark:text-slate-400">{team.lost}</td>
                                            <td className="px-3 py-4 text-center hidden sm:table-cell text-slate-500">{team.pointsFor}</td>
                                            <td className="px-3 py-4 text-center hidden sm:table-cell text-slate-500">{team.pointsAgainst}</td>
                                            <td className="px-1.5 sm:px-3 py-2.5 sm:py-4 text-center font-medium">
                                                <span className={`${team.pointsDiff > 0 ? "text-green-600 dark:text-green-400" : (team.pointsDiff < 0 ? "text-red-500 dark:text-red-400" : "text-slate-500")}`}>
                                                    {team.pointsDiff > 0 ? `+${team.pointsDiff}` : team.pointsDiff}
                                                </span>
                                            </td>
                                            {hasBonusPoints && (
                                                <td className="px-3 py-4 text-center hidden sm:table-cell font-medium text-slate-700 dark:text-slate-300">
                                                    {team.bonusPoints ?? 0}
                                                </td>
                                            )}
                                            <td className="px-1.5 sm:px-3 py-2.5 sm:py-4 text-center">
                                                <span className="inline-block min-w-[2rem] py-1 px-2 rounded-lg bg-slate-100 dark:bg-white/10 text-slate-900 dark:text-white font-black">
                                                    {team.points}
                                                </span>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                    </div>
                );
            })}
        </div>
    );
};

export default StandingsTable;
