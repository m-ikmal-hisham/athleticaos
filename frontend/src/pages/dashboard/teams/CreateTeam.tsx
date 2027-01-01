import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/Button';
import { GlassCard } from '@/components/GlassCard';
import { PageHeader } from '@/components/PageHeader';
import { SearchableSelect } from '@/components/SearchableSelect';
import { ArrowLeft } from '@phosphor-icons/react';
import { createTeam } from '@/api/teams.api';
import { fetchOrganisations, Organisation } from '@/api/organisations.api';
import { MALAYSIA_STATES } from '@/constants/malaysia-geo';
import { COUNTRY_OPTIONS } from '@/constants/country-codes';
import { showToast } from '@/lib/customToast';
import { TeamCategory, AgeGroup, TeamType } from '@/types';
import { isTeamStateRequired } from '@/utils/teamState';
import { ImageUpload } from '@/components/common/ImageUpload';
import { AGE_GROUP_OPTIONS } from '@/constants/ageGroups';
import { formatTeamType } from '@/utils/formatters';

const TEAM_TYPE_VALUES: TeamType[] = [
    TeamType.CLUB,
    TeamType.SCHOOL,
    TeamType.IPT,
    TeamType.STATE,
    TeamType.NATIONAL,
    TeamType.INVITATIONAL,
];

export const CreateTeam = () => {
    const { t } = useTranslation(['teams', 'common']);
    const navigate = useNavigate();
    const [loading, setLoading] = useState(false);
    const [organisations, setOrganisations] = useState<Organisation[]>([]);

    // Form Stats
    const [name, setName] = useState("");
    const [shortName, setShortName] = useState("");
    const [logoUrl, setLogoUrl] = useState("");
    const [organisationId, setOrganisationId] = useState("");
    const [teamType, setTeamType] = useState<TeamType>(TeamType.CLUB);
    const [countryCode, setCountryCode] = useState("MY");
    const [countryManuallySet, setCountryManuallySet] = useState(false);
    const [division, setDivision] = useState("");
    const [category, setCategory] = useState<TeamCategory | "">("");
    const [ageGroup, setAgeGroup] = useState<AgeGroup | "">("");
    const [state, setState] = useState("");

    useEffect(() => {
        const loadReferenceData = async () => {
            try {
                const orgsRes = await fetchOrganisations();
                setOrganisations(orgsRes);
            } catch (err) {
                console.error("Failed to load reference data:", err);
                showToast.error("Failed to load organisations");
            }
        };
        loadReferenceData();
    }, []);

    const handleOrganisationChange = (orgId: string) => {
        setOrganisationId(orgId);
        if (!countryManuallySet) {
            const selectedOrg = organisations.find(o => o.id === orgId);
            const orgCountry = selectedOrg?.countryCode?.trim().toUpperCase();
            setCountryCode(orgCountry && /^[A-Z]{2}$/.test(orgCountry) ? orgCountry : 'MY');
        }
    };

    const stateRequired = isTeamStateRequired(countryCode, teamType);
    const malaysiaStateOptions = MALAYSIA_STATES.map(s => ({ value: s.name, label: s.name }));
    const stateOptions = stateRequired
        ? malaysiaStateOptions
        : [{ value: '', label: t('teams:form.noState') }, ...malaysiaStateOptions];

    const validate = () => {
        if (!name.trim()) return "Team name is required";
        if (shortName && shortName.length > 5) return "Short name must be at most 5 characters";
        if (!organisationId) return "Organisation is required";
        if (!category) return "Category is required";
        if (!ageGroup) return "Age group is required";
        if (!division) return "Division is required";
        if (stateRequired && !state.trim()) return "State is required";
        return null;
    };

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        const error = validate();
        if (error) {
            showToast.error(error);
            return;
        }

        setLoading(true);

        const payload = {
            name,
            shortName: shortName || undefined,
            logoUrl: logoUrl || undefined,
            organisationId,
            teamType,
            countryCode: countryCode || undefined,
            division,
            category: category as string, // Cast to string if API expects string but types are Enum
            ageGroup: ageGroup as string,
            state: state || undefined,
        };

        try {
            await createTeam(payload);
            showToast.success("Team created successfully");
            navigate('/dashboard/teams');
        } catch (error: any) {
            console.error(error);
            showToast.error(error?.response?.data?.message || 'Failed to create team');
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            <div className="flex items-center gap-4">
                <Button variant="ghost" size="sm" onClick={() => navigate('/dashboard/teams')}>
                    <ArrowLeft className="w-5 h-5" />
                </Button>
                <PageHeader
                    title="Add Team"
                    description="Register a new team for competition"
                />
            </div>

            <GlassCard className="max-w-3xl mx-auto p-8">
                <form onSubmit={handleSubmit} className="space-y-8">

                    {/* Basic Information */}
                    <div className="space-y-6">
                        <div className="grid grid-cols-1 gap-6">
                            <div className="space-y-1.5">
                                <label className="text-sm font-medium text-muted-foreground">Team Name *</label>
                                <input
                                    type="text"
                                    value={name}
                                    onChange={(e) => setName(e.target.value)}
                                    className="input-base w-full"
                                    placeholder="e.g. KL Tigers"
                                    required
                                    aria-label="Team Name"
                                />
                            </div>

                            <div className="flex justify-center mb-6">
                                <ImageUpload
                                    value={logoUrl}
                                    onChange={setLogoUrl}
                                    label="Team Logo"
                                    purpose="logo"
                                    className="w-[200px] max-w-full text-center"
                                />
                            </div>

                            <div className="space-y-1.5">
                                <label className="text-sm font-medium text-muted-foreground">Short Name (Max 5)</label>
                                <input
                                    type="text"
                                    value={shortName}
                                    onChange={(e) => setShortName(e.target.value.toUpperCase().slice(0, 5))}
                                    className="input-base w-full uppercase"
                                    placeholder="e.g. KLT"
                                    maxLength={5}
                                    aria-label="Short Name"
                                />
                            </div>

                            <div className="space-y-1.5">
                                <SearchableSelect
                                    label="Organisation"
                                    required
                                    placeholder="Select Organisation"
                                    value={organisationId}
                                    onChange={(value) => handleOrganisationChange(value as string)}
                                    options={organisations
                                        .sort((a, b) => a.name.localeCompare(b.name))
                                        .map(org => ({
                                            value: org.id,
                                            label: `${org.name} (${org.type})`
                                        }))}
                                />
                            </div>
                        </div>

                        <div className="border-t border-white/10 pt-6">
                            <h3 className="text-sm font-semibold text-primary-500 uppercase tracking-wider mb-4">
                                Classification
                            </h3>
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                                <div className="space-y-1.5">
                                    <SearchableSelect
                                        label={t('common:filter.teamType')}
                                        required
                                        placeholder={t('teams:form.selectTeamType')}
                                        value={teamType}
                                        onChange={(value) => setTeamType(value as TeamType)}
                                        options={TEAM_TYPE_VALUES.map(v => ({
                                            value: v,
                                            label: formatTeamType(v, t),
                                        }))}
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    <SearchableSelect
                                        label={t('common:filter.country')}
                                        required
                                        placeholder={t('teams:form.selectCountry')}
                                        value={countryCode}
                                        onChange={(value) => {
                                            const next = String(value);
                                            setCountryCode(next);
                                            setCountryManuallySet(true);
                                            if (next !== 'MY') {
                                                setState('');
                                            }
                                        }}
                                        options={COUNTRY_OPTIONS.map(c => ({
                                            value: c.value,
                                            label: c.label,
                                        }))}
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    <SearchableSelect
                                        label="Category"
                                        required
                                        placeholder="Select..."
                                        value={category}
                                        onChange={(value) => setCategory(value as TeamCategory)}
                                        options={[
                                            { value: 'MEN', label: "Men's" },
                                            { value: 'WOMEN', label: "Women's" },
                                            { value: 'MIXED', label: "Mixed" }
                                        ]}
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    <SearchableSelect
                                        label="Age Group"
                                        required
                                        placeholder="Select..."
                                        value={ageGroup}
                                        onChange={(value) => setAgeGroup(value as AgeGroup)}
                                        options={AGE_GROUP_OPTIONS}
                                    />
                                </div>
                            </div>
                        </div>

                        <div className="border-t border-white/10 pt-6">
                            <h3 className="text-sm font-semibold text-primary-500 uppercase tracking-wider mb-4">
                                Competition Details
                            </h3>
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                                <div className="space-y-1.5">
                                    <SearchableSelect
                                        label="Division"
                                        required
                                        placeholder="Select Division"
                                        value={division}
                                        onChange={(value) => setDivision(value as string)}
                                        options={[
                                            { value: 'Super League', label: 'Super League' },
                                            { value: 'Premier League', label: 'Premier League' },
                                            { value: 'National Rugby Championship', label: 'National Rugby Championship' },
                                            { value: 'Super School Rugby', label: 'Super School Rugby' },
                                            { value: 'Sukma', label: 'Sukma' },
                                            { value: 'MSSM', label: 'MSSM' },
                                            { value: 'Club Championship', label: 'Club Championship' },
                                            { value: 'Division 1', label: 'Division 1' },
                                            { value: 'Division 2', label: 'Division 2' },
                                        ]}
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    {countryCode === 'MY' ? (
                                        <SearchableSelect
                                            label="State"
                                            required={stateRequired}
                                            placeholder="Select State"
                                            value={state}
                                            onChange={(value) => setState(value as string)}
                                            options={stateOptions}
                                        />
                                    ) : (
                                        <>
                                            <label className="text-sm font-medium text-muted-foreground">State / Region</label>
                                            <input
                                                type="text"
                                                value={state}
                                                onChange={(e) => setState(e.target.value)}
                                                className="input-base w-full"
                                                placeholder="Optional"
                                                aria-label="State / Region"
                                            />
                                        </>
                                    )}
                                </div>
                            </div>
                        </div>
                    </div>

                    <div className="flex justify-end gap-3 pt-6 border-t border-white/10">
                        <Button type="button" variant="cancel" onClick={() => navigate('/dashboard/teams')}>
                            Cancel
                        </Button>
                        <Button type="submit" disabled={loading}>
                            {loading ? 'Creating...' : 'Create Team'}
                        </Button>
                    </div>

                </form>
            </GlassCard>
        </div>
    );
};
