import React, { useState, useEffect, useMemo } from 'react';
import { Modal } from '@/components/Modal';
import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { Select } from '@/components/Select';
import { showToast } from '@/lib/customToast';
import { createPerson } from '@/api/persons.api';
import { fetchOrganisations, Organisation } from '@/api/organisations.api';
import { useAuthStore } from '@/store/auth.store';
import { Buildings, MagnifyingGlass } from '@phosphor-icons/react';
import { PossibleDuplicateDialog, PossibleDuplicateMatchItem } from './PossibleDuplicateDialog';

interface CreatePersonModalProps {
    isOpen: boolean;
    onClose: () => void;
    organisationId: string;
    onSuccess: () => void;
}

export const CreatePersonModal: React.FC<CreatePersonModalProps> = ({ isOpen, onClose, organisationId, onSuccess }) => {
    const { user } = useAuthStore();
    const isSuperAdmin = user?.roles?.includes('ROLE_SUPER_ADMIN');

    const [loading, setLoading] = useState(false);
    const [organisations, setOrganisations] = useState<Organisation[]>([]);
    const [orgsLoading, setOrgsLoading] = useState(false);
    const [selectedOrgId, setSelectedOrgId] = useState<string>(organisationId || '');
    const [orgSearchQuery, setOrgSearchQuery] = useState('');
    const [isOrgDropdownOpen, setIsOrgDropdownOpen] = useState(false);
    const [duplicateData, setDuplicateData] = useState<{
        visibleMatches: PossibleDuplicateMatchItem[];
        otherOrganisationsCount: number;
    } | null>(null);
    const [showDuplicateDialog, setShowDuplicateDialog] = useState(false);

    const [formData, setFormData] = useState({
        firstName: '',
        lastName: '',
        dob: '',
        gender: '',
        nationality: 'Malaysian',
        email: '',
        phone: '',
        nationalPlayerStatus: 'NONE',
        isPlayer: false,
        isOfficial: false,
        isStaff: false
    });

    const [emailError, setEmailError] = useState('');

    const hasAnyRole = formData.isPlayer || formData.isOfficial || formData.isStaff;

    // Load organisations when Super Admin opens with a role selected
    useEffect(() => {
        if (isOpen && isSuperAdmin && hasAnyRole && organisations.length === 0) {
            loadOrganisations();
        }
        if (isOpen) {
            setEmailError('');
        }
    }, [isOpen, isSuperAdmin, hasAnyRole, organisations.length]);

    // For non-Super Admin, always pre-select their org
    useEffect(() => {
        if (!isSuperAdmin && organisationId) {
            setSelectedOrgId(organisationId);
        }
    }, [isSuperAdmin, organisationId]);

    const loadOrganisations = async () => {
        setOrgsLoading(true);
        try {
            const orgs = await fetchOrganisations();
            setOrganisations(orgs);
        } catch (err) {
            console.error('Failed to load organisations', err);
            showToast.error('Failed to load organisations');
        } finally {
            setOrgsLoading(false);
        }
    };

    const filteredOrgs = useMemo(() => {
        if (!orgSearchQuery) return organisations;
        const q = orgSearchQuery.toLowerCase();
        return organisations.filter(o => o.name.toLowerCase().includes(q));
    }, [organisations, orgSearchQuery]);

    const selectedOrgName = useMemo(() => {
        if (!selectedOrgId) return '';
        const org = organisations.find(o => o.id === selectedOrgId);
        if (org) return org.name;
        // For non-super admin, show org name from user context
        if (user?.organisationName) return user.organisationName;
        return 'Selected Organisation';
    }, [selectedOrgId, organisations, user]);

    const submitPerson = async (confirmPossibleDuplicate = false) => {
        // Validate organisation if any role is selected
        if (hasAnyRole && !selectedOrgId) {
            showToast.error('Please select an organisation when assigning a role.');
            return;
        }

        const orgIdToUse = hasAnyRole ? selectedOrgId : (organisationId || selectedOrgId);

        if (!orgIdToUse) {
            showToast.error('Organisation is required to register a person.');
            return;
        }

        if (!formData.email.trim()) {
            setEmailError('Email is required.');
            showToast.error('Email is required.');
            return;
        }

        setLoading(true);
        try {
            const payload = {
                ...formData,
                email: formData.email.trim(),
                confirmPossibleDuplicate
            };
            await createPerson(orgIdToUse, payload);
            showToast.success('Person created successfully');
            setShowDuplicateDialog(false);
            onSuccess();
            onClose();
            // Reset form
            setFormData({
                firstName: '',
                lastName: '',
                dob: '',
                gender: '',
                nationality: 'Malaysian',
                email: '',
                phone: '',
                nationalPlayerStatus: 'NONE',
                isPlayer: false,
                isOfficial: false,
                isStaff: false
            });
            setEmailError('');
            setSelectedOrgId(organisationId || '');
            setOrgSearchQuery('');
        } catch (error: any) {
            console.error('Create failed', error);
            const errData = error.response?.data;
            if (errData?.errorCode === 'POSSIBLE_DUPLICATE_PERSON') {
                setDuplicateData({
                    visibleMatches: errData.matches || [],
                    otherOrganisationsCount: errData.otherOrganisationMatches || 0
                });
                setShowDuplicateDialog(true);
            } else if (errData?.errorCode === 'EMAIL_REQUIRED') {
                setEmailError(errData.message || 'Email is required.');
                showToast.error(errData.message || 'Email is required.');
            } else if (errData?.errorCode === 'DUPLICATE_EMAIL') {
                setEmailError(errData.message || 'A person with this email already exists.');
                showToast.error(errData.message || 'A person with this email already exists.');
            } else {
                showToast.error(errData?.message || 'Failed to create person');
            }
        } finally {
            setLoading(false);
        }
    };

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        await submitPerson(false);
    };

    return (
        <Modal isOpen={isOpen} onClose={onClose} title="Register New Person" size="md">
            <form onSubmit={handleSubmit} className="space-y-4">
                <div className="grid grid-cols-2 gap-4">
                    <div>
                        <label className="text-sm font-medium mb-1 block">First Name</label>
                        <Input
                            required
                            value={formData.firstName}
                            onChange={(e) => setFormData({ ...formData, firstName: e.target.value })}
                        />
                    </div>
                    <div>
                        <label className="text-sm font-medium mb-1 block">Last Name</label>
                        <Input
                            required
                            value={formData.lastName}
                            onChange={(e) => setFormData({ ...formData, lastName: e.target.value })}
                        />
                    </div>
                </div>


                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                        <label className="text-sm font-medium mb-1 block">Date of Birth</label>
                        <Input
                            type="date"
                            required
                            value={formData.dob}
                            onChange={(e) => setFormData({ ...formData, dob: e.target.value })}
                        />
                    </div>
                    <div>
                        <Select
                            label="Gender"
                            required
                            aria-label="Gender"
                            value={formData.gender}
                            onChange={(val) => setFormData({ ...formData, gender: String(val) })}
                            placeholder="Select gender"
                            options={[
                                { value: '', label: 'Select gender', disabled: true },
                                { value: 'MALE', label: 'Male' },
                                { value: 'FEMALE', label: 'Female' },
                            ]}
                        />
                    </div>
                </div>

                <div>
                    <label className="text-sm font-medium mb-1 block">Nationality</label>
                    <Input
                        required
                        value={formData.nationality}
                        onChange={(e) => setFormData({ ...formData, nationality: e.target.value })}
                    />
                </div>

                {/* Roles & Organisation Section */}
                <div className="bg-black/5 dark:bg-white/5 p-4 rounded-xl border border-border space-y-4">
                    <div>
                        <label className="text-sm font-bold mb-3 block text-foreground">
                            Initial Roles
                            {!hasAnyRole && <span className="text-xs text-muted font-normal ml-1">(Optional)</span>}
                            {hasAnyRole && <span className="text-xs text-amber-500 font-normal ml-1">| Organisation required</span>}
                        </label>
                        <div className="flex flex-col gap-3 sm:flex-row sm:gap-6">
                            <label className="flex items-center gap-2 cursor-pointer group">
                                <input
                                    type="checkbox"
                                    checked={formData.isPlayer}
                                    onChange={(e) => setFormData({ ...formData, isPlayer: e.target.checked })}
                                    className="w-4 h-4 rounded border-gray-300 text-navy dark:text-navy-tint focus:ring-navy cursor-pointer accent-navy dark:accent-navy-tint"
                                />
                                <span className="text-sm font-medium group-hover:text-foreground text-muted">Register as Player</span>
                            </label>
                            <label className="flex items-center gap-2 cursor-pointer group">
                                <input
                                    type="checkbox"
                                    checked={formData.isOfficial}
                                    onChange={(e) => setFormData({ ...formData, isOfficial: e.target.checked })}
                                    className="w-4 h-4 rounded border-gray-300 text-amber-600 focus:ring-amber-500 cursor-pointer accent-navy dark:accent-navy-tint"
                                />
                                <span className="text-sm font-medium group-hover:text-foreground text-muted">Register as Official</span>
                            </label>
                            <label className="flex items-center gap-2 cursor-pointer group">
                                <input
                                    type="checkbox"
                                    checked={formData.isStaff}
                                    onChange={(e) => setFormData({ ...formData, isStaff: e.target.checked })}
                                    className="w-4 h-4 rounded border-gray-300 text-emerald-600 focus:ring-emerald-500 cursor-pointer accent-navy dark:accent-navy-tint"
                                />
                                <span className="text-sm font-medium group-hover:text-foreground text-muted">Register as Staff</span>
                            </label>
                        </div>
                    </div>

                    {/* Organisation Selector — shown when any role is checked */}
                    {hasAnyRole && (
                        <div className="pt-2 border-t border-border/50">
                            <label className="text-sm font-medium mb-1.5 block text-foreground flex items-center gap-1.5">
                                <Buildings className="w-4 h-4 text-navy dark:text-navy-tint" />
                                Assign to Organisation <span className="text-red-500">*</span>
                            </label>

                            {isSuperAdmin ? (
                                /* Super Admin: searchable dropdown of all orgs */
                                <div className="relative">
                                    <button
                                        type="button"
                                        aria-expanded={isOrgDropdownOpen}
                                        aria-label={selectedOrgId ? `Assign to Organisation: ${selectedOrgName}` : 'Assign to Organisation'}
                                        className={`flex items-center h-10 w-full rounded-lg border bg-background px-3 py-2 text-sm text-left cursor-pointer transition-all focus:outline focus:outline-2 focus:outline-transparent focus:outline-offset-2 focus:border-navy dark:focus:border-navy-tint focus:ring-2 focus:ring-navy dark:focus:ring-navy-tint ${
                                            isOrgDropdownOpen
                                                ? 'border-navy dark:border-navy-tint ring-2 ring-navy dark:ring-navy-tint'
                                                : selectedOrgId
                                                    ? 'border-primary-500/50'
                                                    : 'border-input hover:border-primary-500/40'
                                        }`}
                                        onClick={() => setIsOrgDropdownOpen(!isOrgDropdownOpen)}
                                    >
                                        {selectedOrgId ? (
                                            <span className="font-medium text-foreground truncate">{selectedOrgName}</span>
                                        ) : (
                                            <span className="text-muted">Select an organisation...</span>
                                        )}
                                        <svg className={`ml-auto h-4 w-4 text-muted transition-transform ${isOrgDropdownOpen ? 'rotate-180' : ''}`} xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="currentColor">
                                            <path fillRule="evenodd" d="M5.23 7.21a.75.75 0 011.06.02L10 11.168l3.71-3.938a.75.75 0 111.08 1.04l-4.25 4.5a.75.75 0 01-1.08 0l-4.25-4.5a.75.75 0 01.02-1.06z" clipRule="evenodd" />
                                        </svg>
                                    </button>

                                    {isOrgDropdownOpen && (
                                        <div className="absolute z-50 mt-1 w-full max-h-48 overflow-hidden rounded-xl border border-border bg-background shadow-xl">
                                            <div className="p-2 border-b border-border sticky top-0 bg-background">
                                                <div className="relative">
                                                    <MagnifyingGlass className="w-4 h-4 absolute left-2.5 top-1/2 -translate-y-1/2 text-muted" />
                                                    <input
                                                        enterKeyHint="search"
                                                        type="text"
                                                        placeholder="Search organisations..."
                                                        value={orgSearchQuery}
                                                        onChange={(e) => setOrgSearchQuery(e.target.value)}
                                                        className="w-full h-9 sm:h-8 pl-8 pr-3 text-xs leading-snug sm:leading-4 bg-black/5 dark:bg-white/5 rounded-lg border-0"
                                                        autoFocus
                                                    />
                                                </div>
                                            </div>
                                            <div className="overflow-y-auto max-h-36">
                                                {orgsLoading ? (
                                                    <div className="p-4 text-center text-xs text-muted">Loading organisations...</div>
                                                ) : filteredOrgs.length === 0 ? (
                                                    <div className="p-4 text-center text-xs text-muted">No organisations found</div>
                                                ) : (
                                                    filteredOrgs.map((org) => (
                                                        <button
                                                            key={org.id}
                                                            type="button"
                                                            className={`w-full text-left px-3 py-2 text-sm hover:bg-primary-500/10 transition-colors flex items-center gap-2 ${
                                                                selectedOrgId === org.id ? 'bg-primary-500/10 text-primary-600 font-semibold' : 'text-foreground'
                                                            }`}
                                                            onClick={() => {
                                                                setSelectedOrgId(org.id);
                                                                setIsOrgDropdownOpen(false);
                                                                setOrgSearchQuery('');
                                                            }}
                                                        >
                                                            {org.logoUrl ? (
                                                                <img src={org.logoUrl} alt="" className="w-5 h-5 rounded-full object-contain bg-white border border-border p-0.5 flex-shrink-0" />
                                                            ) : (
                                                                <div className="w-5 h-5 rounded-full bg-slate-200 dark:bg-slate-700 flex items-center justify-center flex-shrink-0">
                                                                    <Buildings className="w-3 h-3 text-black/60 dark:text-white/60" weight="bold" />
                                                                </div>
                                                            )}
                                                            <span className="truncate">{org.name}</span>
                                                            {org.orgLevel && (
                                                                <span className="ml-auto text-label text-muted flex-shrink-0">{org.orgLevel}</span>
                                                            )}
                                                        </button>
                                                    ))
                                                )}
                                            </div>
                                        </div>
                                    )}
                                </div>
                            ) : (
                                /* Non-Super Admin: read-only display of their own org */
                                <div className="flex items-center h-10 w-full rounded-lg border border-border bg-black/5 dark:bg-white/5 px-3 py-2 text-sm">
                                    <Buildings className="w-4 h-4 text-muted mr-2 flex-shrink-0" />
                                    <span className="font-medium text-foreground truncate">{user?.organisationName || 'Your Organisation'}</span>
                                    <span className="ml-auto text-label text-muted">Auto-assigned</span>
                                </div>
                            )}
                        </div>
                    )}
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                        <label className="text-sm font-medium mb-1 block">Email *</label>
                        <Input
                            type="email"
                            autoComplete="off"
                            required
                            aria-invalid={Boolean(emailError)}
                            value={formData.email}
                            onChange={(e) => {
                                setFormData({ ...formData, email: e.target.value });
                                if (emailError) setEmailError('');
                            }}
                        />
                        {emailError && (
                            <p className="text-xs text-red-500 mt-1">{emailError}</p>
                        )}
                    </div>
                    <div>
                        <label className="text-sm font-medium mb-1 block">Phone</label>
                        <Input
                            type="tel"
                            autoComplete="off"
                            value={formData.phone}
                            onChange={(e) => setFormData({ ...formData, phone: e.target.value })}
                        />
                    </div>
                </div>

                <div className="flex justify-end gap-3 pt-4 border-t">
                    <Button type="button" variant="outline" onClick={onClose}>
                        Cancel
                    </Button>
                    <Button type="submit" disabled={loading || (hasAnyRole && !selectedOrgId)}>
                        {loading ? 'Creating...' : 'Register Person'}
                    </Button>
                </div>
            </form>

            {showDuplicateDialog && duplicateData && (
                <PossibleDuplicateDialog
                    isOpen={showDuplicateDialog}
                    onClose={() => setShowDuplicateDialog(false)}
                    onConfirmAnyway={() => submitPerson(true)}
                    visibleMatches={duplicateData.visibleMatches}
                    otherOrganisationsCount={duplicateData.otherOrganisationsCount}
                    isSubmitting={loading}
                    title="Possible duplicate person detected"
                    confirmButtonText="Create anyway"
                />
            )}
        </Modal>
    );
};
