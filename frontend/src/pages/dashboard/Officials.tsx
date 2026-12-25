import React, { useEffect, useState } from 'react';
import { getAllOfficials, OfficialRegistryDTO } from '@/api/officials.api';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/Card';
import { Button } from '@/components/Button';
import { Plus } from '@phosphor-icons/react';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/Table';
import { useAuthStore } from '@/store/auth.store';
import { RegisterOfficialModal } from '@/components/admin/officials/RegisterOfficialModal';
import { Badge } from '@/components/Badge';
import { RecordCard, RecordCardList } from '@/components/RecordCard';
import { useIsCompactViewport } from '@/hooks/useIsCompactViewport';
import { WORLD_RUGBY_LOGO_SRC } from '@/config/brand';

const Officials: React.FC = () => {
    const isCompact = useIsCompactViewport();
    const { user } = useAuthStore();
    const [officials, setOfficials] = useState<OfficialRegistryDTO[]>([]);
    const [loading, setLoading] = useState(true);
    const [isRegisterModalOpen, setIsRegisterModalOpen] = useState(false);

    useEffect(() => {
        loadOfficials();
    }, []);

    const loadOfficials = async () => {
        setLoading(true);
        try {
            const data = await getAllOfficials();
            setOfficials(data);
        } catch (err) {
            console.error("Failed to load officials", err);
        } finally {
            setLoading(false);
        }
    };

    if (loading) return <div>Loading officials...</div>;

    const isAdmin = user?.roles?.some(r => ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN'].includes(r));

    const isOfficialActive = (official: OfficialRegistryDTO) => Boolean(official.isActive || official.active);

    const renderWorldRugbyBadge = () => (
        <div className="flex items-center gap-1 bg-blue-50/50 w-fit px-1.5 py-0.5 rounded border border-blue-100" title="World Rugby Certified">
            <img
                src={WORLD_RUGBY_LOGO_SRC}
                alt="WR"
                className="h-3 w-3 object-contain"
            />
            <span className="text-label text-navy dark:text-navy-tint">Certified</span>
        </div>
    );

    return (
        <div className="space-y-6">
            <div className="flex justify-between items-center">
                <h1 className="text-h1">Officials Registry</h1>
                {isAdmin && (
                    <Button onClick={() => setIsRegisterModalOpen(true)}>
                        <Plus className="w-4 h-4 mr-2" />
                        Register Official
                    </Button>
                )}
            </div>

            <Card>
                <CardHeader>
                    <CardTitle>Registered Officials</CardTitle>
                </CardHeader>
                <CardContent>
                    {isCompact ? (
                        officials.length === 0 ? (
                            <div className="text-center py-4 text-content-secondary">No officials registered.</div>
                        ) : (
                            <RecordCardList aria-label="Registered officials">
                                {officials.map((official) => {
                                    const active = isOfficialActive(official);
                                    return (
                                        <RecordCard
                                            key={official.id}
                                            title={`${official.firstName} ${official.lastName}`}
                                            status={
                                                <Badge variant={active ? 'default' : 'secondary'}>
                                                    {active ? 'Active' : 'Inactive'}
                                                </Badge>
                                            }
                                            fields={[
                                                { label: 'Role', value: official.primaryRole },
                                                {
                                                    label: 'Level',
                                                    value: official.accreditationLevel
                                                        ? <Badge variant="outline">{official.accreditationLevel}</Badge>
                                                        : undefined,
                                                    fullWidth: true,
                                                },
                                                { label: 'Badge #', value: official.badgeNumber },
                                                {
                                                    label: 'World Rugby',
                                                    value: official.isWorldRugbyCertified ? renderWorldRugbyBadge() : undefined,
                                                },
                                            ]}
                                        />
                                    );
                                })}
                            </RecordCardList>
                        )
                    ) : (
                    <Table>
                        <TableHeader>
                            <TableRow>
                                <TableHead>Name</TableHead>
                                <TableHead>Role</TableHead>
                                <TableHead>Level</TableHead>
                                <TableHead>Badge #</TableHead>
                                <TableHead>Status</TableHead>
                            </TableRow>
                        </TableHeader>
                        <TableBody>
                            {officials.length === 0 ? (
                                <TableRow>
                                    <TableCell colSpan={5} className="text-center py-4">No officials registered.</TableCell>
                                </TableRow>
                            ) : (
                                officials.map((official) => {
                                    const active = isOfficialActive(official);
                                    return (
                                    <TableRow key={official.id}>
                                        <TableCell className="font-medium">
                                            {official.firstName} {official.lastName}
                                        </TableCell>
                                        <TableCell>
                                            <div className="flex flex-col gap-1">
                                                <span>{official.primaryRole}</span>
                                                {official.isWorldRugbyCertified && (
                                                    <div className="mt-1">
                                                        {renderWorldRugbyBadge()}
                                                    </div>
                                                )}
                                            </div>
                                        </TableCell>
                                        <TableCell>
                                            <Badge variant="outline">{official.accreditationLevel}</Badge>
                                        </TableCell>
                                        <TableCell>{official.badgeNumber}</TableCell>
                                        <TableCell>
                                            <Badge variant={active ? 'default' : 'secondary'}>
                                                {active ? 'Active' : 'Inactive'}
                                            </Badge>
                                        </TableCell>
                                    </TableRow>
                                    );
                                })
                            )}
                        </TableBody>
                    </Table>
                    )}
                </CardContent>
            </Card>

            <RegisterOfficialModal
                isOpen={isRegisterModalOpen}
                onClose={() => setIsRegisterModalOpen(false)}
                onSuccess={loadOfficials}
            />
        </div>
    );
};

export default Officials;
