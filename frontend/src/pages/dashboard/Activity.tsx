import { useCallback, useEffect, useState } from 'react';
import { MagnifyingGlass, Funnel, ArrowsClockwise } from '@phosphor-icons/react';
import { PageHeader } from '@/components/PageHeader';
import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { Card, CardContent } from '@/components/Card';
import {
    Table,
    TableBody,
    TableCell,
    TableHead,
    TableHeader,
    TableRow,
} from '@/components/Table';
import { Badge, type BadgeVariant } from '@/components/Badge';
import { RecordCard, RecordCardList } from '@/components/RecordCard';
import { useIsCompactViewport } from '@/hooks/useIsCompactViewport';
import { useAuditStore } from '@/store/audit.store';
import { useAuthStore } from '@/store/auth.store';
import { formatActivitySummary } from '@/utils/activitySummary';
import { format } from 'date-fns';

const ACTIVITY_PAGE = 0;
const ACTIVITY_PAGE_SIZE = 20;

export default function Activity() {
    const isCompact = useIsCompactViewport();
    const { user: currentUser } = useAuthStore();
    const { logs, isLoading, totalElements, fetchGlobalLogs, fetchOrgLogs, fetchUserLogs } = useAuditStore();

    const isSuperAdmin = currentUser?.roles?.includes('ROLE_SUPER_ADMIN');
    const isOrgAdmin = currentUser?.roles?.includes('ROLE_ORG_ADMIN');

    // Set default tab based on user role
    const getDefaultTab = (): 'global' | 'org' | 'user' => {
        if (isSuperAdmin) return 'global';
        if (isOrgAdmin) return 'org';
        return 'user';
    };

    const [activeTab, setActiveTab] = useState<'global' | 'org' | 'user'>(getDefaultTab());
    const [searchQuery, setSearchQuery] = useState('');

    const loadLogs = useCallback(() => {
        const params = { page: ACTIVITY_PAGE, size: ACTIVITY_PAGE_SIZE };
        if (activeTab === 'global' && isSuperAdmin) {
            fetchGlobalLogs(params);
        } else if (activeTab === 'org' && (isOrgAdmin || isSuperAdmin) && currentUser?.organisationId) {
            fetchOrgLogs(currentUser.organisationId, params);
        } else if (currentUser?.id) {
            fetchUserLogs(currentUser.id, params);
        }
    }, [
        activeTab,
        isSuperAdmin,
        isOrgAdmin,
        currentUser?.organisationId,
        currentUser?.id,
        fetchGlobalLogs,
        fetchOrgLogs,
        fetchUserLogs,
    ]);

    useEffect(() => {
        loadLogs();
    }, [loadLogs]);

    const handleTabChange = (tab: 'global' | 'org' | 'user') => {
        setActiveTab(tab);
    };

    const getActionBadgeVariant = (actionType: string): BadgeVariant => {
        if (actionType.includes('CREATED')) return 'success';
        if (actionType.includes('UPDATED')) return 'warning';
        if (actionType.includes('DELETED')) return 'destructive';
        if (actionType.includes('LOGIN')) return 'default';
        return 'secondary';
    };

    const formatTimestamp = (timestamp: string) =>
        format(new Date(timestamp), 'MMM d, yyyy HH:mm:ss');

    const trimmedSearch = searchQuery.trim().toLowerCase();
    const filteredLogs = trimmedSearch
        ? logs.filter(log =>
            log.entitySummary.toLowerCase().includes(trimmedSearch) ||
            log.actionType.toLowerCase().includes(trimmedSearch) ||
            log.actorEmail.toLowerCase().includes(trimmedSearch)
        )
        : logs;

    const summaryText = formatActivitySummary({
        shownCount: filteredLogs.length,
        loadedCount: logs.length,
        totalCount: totalElements,
        hasSearch: trimmedSearch.length > 0,
    });

    return (
        <div className="space-y-6">
            <PageHeader
                title="Activity & Logs"
                description="Track system activity and audit logs"
                action={
                    <Button variant="outline" size="sm" onClick={loadLogs}>
                        <ArrowsClockwise className={`w-4 h-4 mr-2 ${isLoading ? 'animate-spin' : ''}`} />
                        Refresh
                    </Button>
                }
            />

            {/* Tabs */}
            <div className="flex space-x-1 bg-glass-bg/50 p-1 rounded-lg w-fit border border-line-subtle">
                <button
                    onClick={() => handleTabChange('user')}
                    className={`px-4 py-2 rounded-md text-sm font-medium transition-all ${activeTab === 'user'
                        ? 'bg-primary-500 text-white shadow-sm'
                        : 'text-muted-foreground hover:text-foreground hover:bg-white/5'
                        }`}
                >
                    My Activity
                </button>
                {(isOrgAdmin || isSuperAdmin) && (
                    <button
                        onClick={() => handleTabChange('org')}
                        className={`px-4 py-2 rounded-md text-sm font-medium transition-all ${activeTab === 'org'
                            ? 'bg-primary-500 text-white shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-white/5'
                            }`}
                    >
                        Organisation
                    </button>
                )}
                {isSuperAdmin && (
                    <button
                        onClick={() => handleTabChange('global')}
                        className={`px-4 py-2 rounded-md text-sm font-medium transition-all ${activeTab === 'global'
                            ? 'bg-primary-500 text-white shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-white/5'
                            }`}
                    >
                        Global System
                    </button>
                )}
            </div>

            <Card className="p-4 sm:p-6">
                <CardContent className="p-0">
                    <div className="px-0 py-4 sm:p-4 border-b border-line-subtle flex justify-between items-center">
                        <div className="relative w-full max-w-md">
                            <MagnifyingGlass className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-muted" />
                            <Input
                                enterKeyHint="search"
                                placeholder="Search logs..."
                                className="pl-9 bg-glass-bg/50"
                                value={searchQuery}
                                onChange={(e) => setSearchQuery(e.target.value)}
                            />
                        </div>
                        <div className="flex items-center gap-2">
                            <Button variant="ghost" size="sm">
                                <Funnel className="w-4 h-4 mr-2" />
                                Filter
                            </Button>
                        </div>
                    </div>

                    {isCompact ? (
                        isLoading ? (
                            <div className="text-center py-8 px-4 text-muted-foreground">Loading logs...</div>
                        ) : filteredLogs.length === 0 ? (
                            <div className="text-center py-8 px-4 text-muted-foreground">No activity found</div>
                        ) : (
                            <RecordCardList className="py-4" aria-label="Activity logs">
                                {filteredLogs.map((log) => (
                                    <RecordCard
                                        key={log.id}
                                        title={
                                            <Badge
                                                variant={getActionBadgeVariant(log.actionType)}
                                                className="text-xs whitespace-nowrap"
                                            >
                                                {log.actionType}
                                            </Badge>
                                        }
                                        subtitle={
                                            <span className="tabular-nums">
                                                {formatTimestamp(log.timestamp)}
                                            </span>
                                        }
                                        fields={[
                                            { label: 'Summary', value: log.entitySummary, fullWidth: true },
                                            { label: 'Actor', value: log.actorEmail, fullWidth: true },
                                            { label: 'Role', value: log.actorRole, fullWidth: true },
                                            { label: 'IP Address', value: log.ipAddress || undefined },
                                        ]}
                                    />
                                ))}
                            </RecordCardList>
                        )
                    ) : (
                    <Table>
                        <TableHeader className="border-b border-border/60">
                            <TableRow className="hover:bg-transparent">
                                <TableHead className="text-xs font-medium text-muted-foreground">Timestamp</TableHead>
                                <TableHead className="text-xs font-medium text-muted-foreground">Action</TableHead>
                                <TableHead className="text-xs font-medium text-muted-foreground">Actor</TableHead>
                                <TableHead className="text-xs font-medium text-muted-foreground">Details</TableHead>
                                <TableHead className="text-xs font-medium text-muted-foreground">IP Address</TableHead>
                            </TableRow>
                        </TableHeader>
                        <TableBody>
                            {isLoading ? (
                                <TableRow>
                                    <TableCell colSpan={5} className="text-center py-8">Loading logs...</TableCell>
                                </TableRow>
                            ) : filteredLogs.length === 0 ? (
                                <TableRow>
                                    <TableCell colSpan={5} className="text-center py-8 text-muted-foreground">
                                        No activity found
                                    </TableCell>
                                </TableRow>
                            ) : (
                                filteredLogs.map((log) => (
                                    <TableRow
                                        key={log.id}
                                        className="hover:bg-muted/30 transition-colors border-b border-border/40"
                                    >
                                        <TableCell className="py-4">
                                            <span className="text-sm text-muted-foreground">
                                                {formatTimestamp(log.timestamp)}
                                            </span>
                                        </TableCell>
                                        <TableCell className="py-4">
                                            <Badge
                                                variant={getActionBadgeVariant(log.actionType)}
                                                className="text-xs"
                                            >
                                                {log.actionType}
                                            </Badge>
                                        </TableCell>
                                        <TableCell className="py-4">
                                            <div className="flex flex-col">
                                                <span className="text-sm font-medium">{log.actorEmail}</span>
                                                <span className="text-xs text-muted-foreground">{log.actorRole}</span>
                                            </div>
                                        </TableCell>
                                        <TableCell className="py-4">
                                            <span className="text-sm">{log.entitySummary}</span>
                                        </TableCell>
                                        <TableCell className="py-4">
                                            <span className="text-xs text-muted-foreground font-mono">
                                                {log.ipAddress || '—'}
                                            </span>
                                        </TableCell>
                                    </TableRow>
                                ))
                            )}
                        </TableBody>
                    </Table>
                    )}

                    <div className="p-4 border-t border-line-subtle flex justify-between items-center text-sm text-muted-foreground">
                        <span>{summaryText}</span>
                    </div>
                </CardContent>
            </Card>
        </div>
    );
}
