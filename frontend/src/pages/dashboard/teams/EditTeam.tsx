import { useState, useEffect } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/Button';
import { GlassCard } from '@/components/GlassCard';
import { PageHeader } from '@/components/PageHeader';
import { SearchableSelect } from '@/components/SearchableSelect';
import { ArrowLeft } from '@phosphor-icons/react';
import { fetchTeamById, updateTeam } from '@/api/teams.api';
import { fetchOrganisations, Organisation } from '@/api/organisations.api';
import { MALAYSIA_STATES } from '@/constants/malaysia-geo';
import { COUNTRY_OPTIONS } from '@/constants/country-codes';
import { showToast } from '@/lib/customToast';
import { TeamCategory, AgeGroup, TeamType } from '@/types';
import { isTeamStateRequired } from '@/utils/teamState';
import { ImageUpload } from '@/components/common/ImageUpload';
import { AGE_GROUP_OPTIONS } from '@/constants/ageGroups';
import { formatTeamType } from '@/utils/formatters';
import {
    buildTeamUpdatePayload,
    readInitialTeamLogoState,
    shouldShowOrganisationLogoHint,
} from '@/utils/teamForm';

const TEAM_TYPE_VALUES: TeamType[] = [
    TeamType.CLUB,
    TeamType.SCHOOL,
    TeamType.IPT,
    TeamType.STATE,
    TeamType.NATIONAL,
    TeamType.INVITATIONAL,
];

export const EditTeam = () => {
    const { t } = useTranslation(['teams', 'common']);
    const { id } = useParams<{ id: string }>();
    const navigate = useNavigate();
    const [loading, setLoading] = useState(true);
    const [saving, setSaving] = useState(false);
    const [organisations, setOrganisations] = useState<Organisation[]>([]);

    // Form Stats
    const [name, setName] = useState("");
    const [shortName, setShortName] = useState("");
    const [logoUrl, setLogoUrl] = useState("");
    const [hasOwnLogoField, setHasOwnLogoField] = useState(false);
    const [logoChanged, setLogoChanged] = useState(false);
    const [initialOrganisationId, setInitialOrganisationId] = useState("");
    const [initialFallbackOrgLogo, setInitialFallbackOrgLogo] = useState("");
    const [organisationId, setOrganisationId] = useState("");
    const [teamType, setTeamType] = useState<TeamType>(TeamType.CLUB);
    const [countryCode, setCountryCode] = useState("MY");
    const [division, setDivision] = useState("");
    const [category, setCategory] = useState<TeamCategory | "">("");
    const [ageGroup, setAgeGroup] = useState<AgeGroup | "">("");
    const [state, setState] = useState("");
    const [status, setStatus] = useState("ACTIVE");

    useEffect(() => {
        const loadData = async () => {
            if (!id) return;
            try {
                setLoading(true);
                const [teamRes, orgsRes] = await Promise.all([
                    fetchTeamById(id),
                    fetchOrganisations()
                ]);

                // Handle loose typing for responses
                const teamData = (teamRes as any).data || teamRes;
                // orgsRes is statically typed as Organisation[] based on API definition, 
                // but safety check in case runtime differs
                const orgsData = Array.isArray(orgsRes) ? orgsRes : ((orgsRes as any).data || []);

                setOrganisations(orgsData);

                // Populate Form
                if (teamData) {
                    const logoState = readInitialTeamLogoState(teamData);
                    setName(teamData.name || "");
                    setShortName(teamData.shortName || "");
                    setLogoUrl(logoState.initialLogoUrl);
                    setHasOwnLogoField(logoState.hasOwnLogoField);
                    setLogoChanged(false);
                    setInitialOrganisationId(teamData.organisationId || "");
                    setInitialFallbackOrgLogo(logoState.initialFallbackOrgLogo);
                    setOrganisationId(teamData.organisationId || "");
                    setTeamType((teamData.teamType as TeamType) || TeamType.CLUB);
                    setCountryCode(teamData.countryCode || "MY");
                    setDivision(teamData.division || "");
                    setCategory(teamData.category as TeamCategory || "");
                    setAgeGroup(teamData.ageGroup as AgeGroup || "");
                    setState(teamData.state || "");
                    setStatus(teamData.status || "ACTIVE");
                }
            } catch (error) {
                console.error("Failed to load team data", error);
                showToast.error("Failed to load team details");
                navigate('/dashboard/teams');
            } finally {
                setLoading(false);
            }
        };
        loadData();
    }, [id, navigate]);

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
        if (!id) return;
        const error = validate();
        if (error) {
            showToast.error(error);
            return;
        }

        setSaving(true);

        const payload = buildTeamUpdatePayload({
            name,
            shortName,
            logoUrl,
            hasOwnLogoField,
            logoChanged,
            organisationId,
            teamType,
            countryCode,
            division,
            category: category as string,
            ageGroup: ageGroup as string,
            state,
            status,
        });

        try {
            await updateTeam(id, payload);
            showToast.success("Team updated successfully");
            navigate('/dashboard/teams');
        } catch (error: any) {
            console.error(error);
            showToast.error(error?.response?.data?.message || 'Failed to update team');
        } finally {
            setSaving(false);
        }
    };

    const handleLogoChange = (url: string) => {
        setLogoUrl(url);
        setLogoChanged(true);
    };

    const selectedOrg = organisations.find((org) => org.id === organisationId);
    const showOrgLogoHint = shouldShowOrganisationLogoHint({
        logoUrl,
        hasOwnLogoField,
        logoChanged,
        organisationLogoUrl: selectedOrg ? (selectedOrg.logoUrl ?? '') : null,
        fallbackOrgLogoUrl: organisationId === initialOrganisationId ? initialFallbackOrgLogo : '',
    });

    if (loading) {
        return (
            <div className="flex items-center justify-center min-h-[400px]">
                <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary-500"></div>
            </div>
        );
    }

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            <div className="flex items-center gap-4">
                <Button variant="ghost" size="sm" onClick={() => navigate('/dashboard/teams')}>
                    <ArrowLeft className="w-5 h-5" />
                </Button>
                <PageHeader
                    title="Edit Team"
                    description={`Editing ${name}`}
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
                                    required
                                    aria-label="Team Name"
                                />
                            </div>

                            <div className="flex flex-col items-center gap-2 mb-6">
                                <ImageUpload
                                    value={logoUrl}
                                    onChange={handleLogoChange}
                                    label="Team Logo"
                                    purpose="logo"
                                    className="w-[200px] max-w-full text-center"
                                />
                                {showOrgLogoHint && (
                                    <p className="text-xs text-content-secondary text-center">
                                        {t('teams:form.usingOrganisationLogo')}
                                    </p>
                                )}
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
                                    value={organisationId}
                                    onChange={(value) => setOrganisationId(value as string)}
                                    options={organisations
                                        .sort((a, b) => a.name.localeCompare(b.name))
                                        .map(org => ({
                                            value: org.id,
                                            label: `${org.name} (${org.type})`
                                        }))}
                                    placeholder="Select Organisation"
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

                        <div className="border-t border-white/10 pt-6">
                            <h3 className="text-sm font-semibold text-primary-500 uppercase tracking-wider mb-4">
                                Status
                            </h3>
                            <div className="space-y-1.5">
                                <SearchableSelect
                                    label="Status"
                                    value={status}
                                    onChange={(value) => setStatus(value as string)}
                                    options={[
                                        { value: 'ACTIVE', label: 'Active' },
                                        { value: 'INACTIVE', label: 'Inactive' },
                                        { value: 'BANNED', label: 'Banned' }
                                    ]}
                                />
                            </div>
                        </div>
                    </div>

                    <div className="flex justify-end gap-3 pt-6 border-t border-white/10">
                        <Button type="button" variant="cancel" onClick={() => navigate('/dashboard/teams')}>
                            Cancel
                        </Button>
                        <Button type="submit" disabled={saving}>
                            {saving ? 'Saving...' : 'Save Changes'}
                        </Button>
                    </div>

                </form>
            </GlassCard>
        </div>
    );
};
