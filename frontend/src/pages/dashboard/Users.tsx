import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';

import { useAuthStore } from '@/store/auth.store';
import { userService } from '@/services/userService';
import { User } from '@/types';
import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { PageHeader } from '@/components/PageHeader';
import { MagnifyingGlass, UserPlus, PencilSimple, Trash, Shield, Crown, User as UserIcon, Buildings, EnvelopeSimple } from '@phosphor-icons/react';
import { Badge } from '@/components/Badge';
import { showToast } from '@/lib/customToast';
import { ConfirmModal } from '@/components/ConfirmModal';
import { GlassCard } from '@/components/GlassCard';
import { UsersSummaryCards } from './components/UsersSummaryCards';
import { formatRoleName } from '@/utils/stringUtils';
import { SEO } from '@/components/common/SEO';

export default function Users() {
    const navigate = useNavigate();
    const { user: currentUser } = useAuthStore();
    const [users, setUsers] = useState<User[]>([]);
    const [loading, setLoading] = useState(true);
    const [searchQuery, setSearchQuery] = useState('');
    const [confirmDelete, setConfirmDelete] = useState<{ isOpen: boolean, userId: string | null }>({
        isOpen: false,
        userId: null
    });
    const [confirmResend, setConfirmResend] = useState<{ isOpen: boolean, user: User | null }>({
        isOpen: false,
        user: null
    });
    const [resending, setResending] = useState(false);

    const fetchUsers = async () => {
        try {
            setLoading(true);
            const data = await userService.getAll();
            setUsers(data);
        } catch (error) {
            console.error('Failed to fetch users:', error);
            showToast.error('Failed to load users');
        } finally {
            setLoading(false);
        }
    };

    useEffect(() => {
        fetchUsers();
    }, []);

    const filteredUsers = users.filter(user =>
        user.firstName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        user.lastName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        user.email.toLowerCase().includes(searchQuery.toLowerCase())
    );

    const activeUsersCount = users.filter(u => u.isActive).length;

    const adminRolesCount = users.filter(u =>
        u.roles?.some(r => ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN'].includes(r))
    ).length;

    const handleDeleteUser = async () => {
        if (!confirmDelete.userId) return;
        try {
            await userService.delete(confirmDelete.userId);
            showToast.success('User deactivated successfully');
            fetchUsers();
            setConfirmDelete({ isOpen: false, userId: null });
        } catch (error) {
            console.error('Failed to deactivate user:', error);
            showToast.error('Failed to deactivate user');
        }
    };

    const handleResendInvite = async () => {
        if (!confirmResend.user) return;
        try {
            setResending(true);
            const res = await userService.resendInvite(confirmResend.user.id);
            if (res.emailSent) {
                showToast.success(`Invitation resent to ${confirmResend.user.email}`);
            } else {
                showToast.info('Invitation link refreshed, but email sending is disabled in this environment.');
            }
            setConfirmResend({ isOpen: false, user: null });
        } catch (error: unknown) {
            console.error('Failed to resend invite:', error);
            const err = error as { response?: { status?: number; data?: { message?: string } }; message?: string };
            const status = err.response?.status;
            const msg = err.response?.data?.message || err.message;
            if (status === 429) {
                showToast.error('Too many resend attempts. Please wait before trying again.');
            } else if (msg) {
                showToast.error(msg);
            } else {
                showToast.error('Failed to resend invitation');
            }
        } finally {
            setResending(false);
        }
    };

    const pendingInvitesCount = users.filter(u => u.inviteStatus === 'INVITED').length;

    const getRoleBadge = (roles: string[]) => {
        const primaryRole = roles[0]?.replace('ROLE_', '');
        let color: 'primary' | 'secondary' | 'outline' | 'destructive' = 'secondary';
        let Icon = UserIcon;

        if (roles.includes('ROLE_SUPER_ADMIN')) {
            color = 'destructive';
            Icon = Crown;
        } else if (roles.includes('ROLE_ORG_ADMIN')) {
            color = 'primary';
            Icon = Buildings; // Using Buildings as a proxy for Org
        } else if (roles.includes('ROLE_CLUB_ADMIN')) {
            color = 'primary';
            Icon = Shield;
        } else if (roles.includes('ROLE_TEAM_MANAGER')) {
            color = 'outline';
            Icon = UserIcon;
        }

        return (
            <Badge variant={color as any} className="gap-1 pl-1 pr-2">
                <Icon className="w-4 h-4" />
                {formatRoleName(primaryRole)}
            </Badge>
        );
    };

    const canManageUsers = currentUser?.roles?.some(r =>
        ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN'].includes(r)
    );

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            <SEO
                title="Users Management"
                description="Manage users, roles, and permissions in your organisation."
                url="/dashboard/users"
            />
            <PageHeader
                title="Users"
                description="Manage users, roles, and permissions."
                action={
                    canManageUsers && (
                        <Button onClick={() => navigate('/dashboard/users/new')} className="gap-2 shadow-lg shadow-primary-500/20">
                            <UserPlus className="w-4 h-4" />
                            Invite User
                        </Button>
                    )
                }
            />

            <UsersSummaryCards
                totalUsers={users.length}
                activeUsers={activeUsersCount}
                pendingInvites={pendingInvitesCount}
                adminRolesCount={adminRolesCount}
            />

            {/* Controls */}
            <div className="flex flex-col md:flex-row gap-4 items-start md:items-center justify-between">
                <div className="relative w-full md:w-96">
                    <MagnifyingGlass className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-muted border-line-subtle" />
                    <Input
                        enterKeyHint="search"
                        placeholder="Search users..."
                        value={searchQuery}
                        onChange={(e) => setSearchQuery(e.target.value)}
                        className="pl-9 bg-glass-bg border-line-subtle focus:border-primary-500/50 transition-colors"
                    />
                </div>
                <div className="text-sm text-muted-foreground hidden sm:block">
                    Showing {filteredUsers.length} of {users.length} users
                </div>
            </div>

            {loading ? (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
                    {Array.from({ length: 8 }).map((_, i) => (
                        <GlassCard key={i} className="h-48 animate-pulse flex flex-col p-6">
                            <div className="w-12 h-12 rounded-full bg-white/5 mb-4" />
                            <div className="w-3/4 h-5 bg-white/5 rounded mb-2" />
                            <div className="w-1/2 h-4 bg-white/5 rounded" />
                        </GlassCard>
                    ))}
                </div>
            ) : filteredUsers.length === 0 ? (
                <div className="flex flex-col items-center justify-center min-h-[400px] border border-dashed border-white/10 rounded-xl bg-white/5 text-center p-8">
                    <div className="w-16 h-16 rounded-full bg-white/5 flex items-center justify-center mb-4">
                        <MagnifyingGlass className="w-8 h-8 text-muted-foreground" />
                    </div>
                    <h3 className="text-xl font-semibold mb-2">No users found</h3>
                    <p className="text-muted-foreground max-w-sm">
                        No users match your search criteria. Try adjusting your search or add a new user.
                    </p>
                </div>
            ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
                    {filteredUsers.map((user) => (
                        <GlassCard
                            key={user.id}
                            className="group relative flex flex-col p-5 hover:bg-white/5 transition-all duration-300 cursor-pointer hover:-translate-y-1 hover:shadow-glass-lg border-white/10"
                            onClick={() => navigate(`/dashboard/users/${user.id}/edit`)}
                        >
                            <div className="flex justify-between items-start mb-4">
                                <div className="flex items-center justify-center w-12 h-12 rounded-full bg-navy/10 text-navy dark:bg-navy-tint/15 dark:text-navy-tint font-bold border border-navy/20 dark:border-navy-tint/30">
                                    {user.firstName[0]}{user.lastName[0]}
                                </div>
                                {/* One status badge, so the badge and the action icons stay on one row:
                                    a pending invite shows "Invited" instead of "Active". */}
                                <div className="flex gap-1 items-center shrink-0">
                                    {user.inviteStatus === 'INVITED' && user.isActive ? (
                                        <Badge
                                            variant="warning"
                                            className="h-5 text-xs px-1.5"
                                        >
                                            Invited
                                        </Badge>
                                    ) : (
                                        <Badge
                                            variant={user.isActive ? 'success' : 'secondary'}
                                            className="h-5 text-xs px-1.5"
                                        >
                                            {user.isActive ? 'Active' : 'Inactive'}
                                        </Badge>
                                    )}
                                    {canManageUsers && (
                                        <>
                                            {user.inviteStatus === 'INVITED' && user.isActive && (
                                                <button
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        setConfirmResend({ isOpen: true, user });
                                                    }}
                                                    className="w-8 h-8 rounded-full flex items-center justify-center text-black/60 dark:text-white/60 hover:bg-navy/10 hover:text-navy dark:hover:bg-navy-tint/15 dark:hover:text-navy-tint focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint transition-colors"
                                                    aria-label="Resend invite"
                                                    title="Resend invite"
                                                >
                                                    <EnvelopeSimple className="w-4 h-4" />
                                                </button>
                                            )}
                                            <button
                                                onClick={(e) => { e.stopPropagation(); navigate(`/dashboard/users/${user.id}/edit`); }}
                                                className="w-8 h-8 rounded-full flex items-center justify-center text-black/60 dark:text-white/60 hover:bg-navy/10 hover:text-navy dark:hover:bg-navy-tint/15 dark:hover:text-navy-tint focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-navy dark:focus-visible:ring-navy-tint transition-colors"
                                                aria-label="Edit user"
                                            >
                                                <PencilSimple className="w-4 h-4" />
                                            </button>
                                            {currentUser?.id !== user.id && (
                                                <button
                                                    onClick={(e) => { e.stopPropagation(); setConfirmDelete({ isOpen: true, userId: user.id }); }}
                                                    className="w-8 h-8 rounded-full flex items-center justify-center text-black/60 dark:text-white/60 hover:bg-crimson/10 hover:text-crimson dark:hover:bg-crimson-tint/15 dark:hover:text-crimson-tint focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-crimson dark:focus-visible:ring-crimson-tint transition-colors"
                                                    aria-label="Delete user"
                                                >
                                                    <Trash className="w-4 h-4" />
                                                </button>
                                            )}
                                        </>
                                    )}
                                </div>
                            </div>

                            <div className="space-y-1 mb-4 flex-1">
                                <h3 className="font-semibold text-lg leading-tight truncate text-foreground group-hover:text-primary-400 transition-colors">
                                    {user.firstName} {user.lastName}
                                </h3>
                                <p className="text-sm text-muted-foreground truncate">{user.email}</p>
                            </div>

                            <div className="pt-4 border-t border-white/5 space-y-2">
                                <div className="flex justify-between items-center text-xs">
                                    <span className="uppercase tracking-wider opacity-60">Role</span>
                                    {getRoleBadge(Array.from(user.roles || []))}
                                </div>
                                <div className="flex justify-between items-center text-xs">
                                    <span className="uppercase tracking-wider opacity-60">Org</span>
                                    <span className="font-medium text-foreground truncate max-w-[120px]" title={user.organisationName}>
                                        {user.organisationName || '-'}
                                    </span>
                                </div>
                            </div>
                        </GlassCard>
                    ))}
                </div>
            )}

            <ConfirmModal
                isOpen={confirmDelete.isOpen}
                onClose={() => setConfirmDelete({ isOpen: false, userId: null })}
                onConfirm={handleDeleteUser}
                title="Deactivate User"
                message="Are you sure you want to deactivate this user? They will no longer be able to log in."
            />

            <ConfirmModal
                isOpen={confirmResend.isOpen}
                onClose={() => setConfirmResend({ isOpen: false, user: null })}
                onConfirm={handleResendInvite}
                title="Resend Invitation"
                message={`Resend invitation email to ${confirmResend.user?.email || 'this user'}? The previous link will be invalidated and a fresh link valid for 72 hours will be sent.`}
                confirmText={resending ? 'Sending...' : 'Resend Invite'}
            />
        </div>
    );
}
