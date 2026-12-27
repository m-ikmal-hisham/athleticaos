import { useState, useEffect, useMemo, useRef, useCallback } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useForm, Controller } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useTranslation } from 'react-i18next';
import {
    formatGender,
    formatCompetitionType,
    formatTournamentLevel,
    formatDisplayDate,
} from '@/utils/formatters';
import { clsx } from 'clsx';
import * as z from 'zod';
import { Button } from '@/components/Button';
import { SearchableSelect } from '@/components/SearchableSelect';
import { GlassCard } from '@/components/GlassCard';
import { PageHeader } from '@/components/PageHeader';
import { Input } from '@/components/Input';
import { ImageUpload } from '@/components/common/ImageUpload';
import { Stepper, StepperFooter, type StepItem } from '@/components/common/Stepper';
import { ArrowLeft, Trash, Plus, PencilSimple } from '@phosphor-icons/react';
import { createTournament } from '@/api/tournaments.api';
import { fetchOrganisations, type Organisation } from '@/api/organisations.api';
import { getSeasons } from '@/api/seasons.api';
import { CreateCategoryRequest } from '@/types';
import { LivestreamLinksEditor } from '@/components/common/LivestreamLinksEditor';
import { livestreamLinksSchema } from '@/utils/validators';
import { showToast } from '@/lib/customToast';
import type { TFunction } from 'i18next';

const createTournamentSchema = (t: TFunction) => {
    const categorySchema = z.object({
        name: z.string().min(1, t('createTournament.validation.categoryNameRequired')),
        gender: z.string().optional(),
        minYear: z.number().optional(),
        maxYear: z.number().optional(),
    });

    return z.object({
        name: z.string().min(3, t('createTournament.validation.nameMin')),
        organiserOrgId: z.string().min(1, t('createTournament.validation.organiserRequired')),
        seasonInput: z.string().min(1, t('createTournament.validation.seasonRequired')),
        competitionType: z.string(),
        level: z.string(),
        venue: z.string().min(1, t('createTournament.validation.venueRequired')),
        startDate: z.string().min(1, t('createTournament.validation.startDateRequired')),
        endDate: z.string().min(1, t('createTournament.validation.endDateRequired')),
        categories: z.array(categorySchema).optional(),
        logoUrl: z.string().optional(),
        bannerUrl: z.string().optional(),
        backgroundUrl: z.string().optional(),
        livestreamLinks: livestreamLinksSchema,
    });
};

type TournamentFormData = z.infer<ReturnType<typeof createTournamentSchema>>;

const STEP_IDS = ['basics', 'format', 'categories', 'logistics', 'review'] as const;

const STEP_FIELDS: (keyof TournamentFormData)[][] = [
    ['name', 'organiserOrgId', 'logoUrl', 'bannerUrl', 'backgroundUrl'],
    ['seasonInput', 'competitionType', 'level'],
    ['categories'],
    ['venue', 'startDate', 'endDate', 'livestreamLinks'],
    [],
];

const REVIEW_STEP_INDEX = STEP_IDS.length - 1;

export const CreateTournament = () => {
    const { t, i18n } = useTranslation(['admin', 'common']);
    const navigate = useNavigate();
    const [searchParams, setSearchParams] = useSearchParams();
    const [loading, setLoading] = useState(false);
    const [organisations, setOrganisations] = useState<Organisation[]>([]);
    const [seasons, setSeasons] = useState<{ id: string; name: string }[]>([]);

    // State for the new category input
    const [newCategory, setNewCategory] = useState<CreateCategoryRequest>({
        name: '',
        gender: 'MALE',
        minYear: undefined,
        maxYear: undefined,
    });

    // State for tournament match venues
    const [venuesList, setVenuesList] = useState<string[]>(['']);

    // Track which steps have been validated via Next so jumping back from Review preserves ticks
    const [passedSteps, setPassedSteps] = useState<Set<string>>(() => new Set());
    const [stepAnnouncement, setStepAnnouncement] = useState('');
    const [isStuck, setIsStuck] = useState(false);

    const sentinelRef = useRef<HTMLDivElement>(null);
    const stickyBarRef = useRef<HTMLDivElement>(null);
    const formCardRef = useRef<HTMLDivElement>(null);

    const tournamentSchema = useMemo(() => createTournamentSchema(t), [t]);

    const stepSchemas = useMemo(
        () => [
            tournamentSchema.pick({
                name: true,
                organiserOrgId: true,
                logoUrl: true,
                bannerUrl: true,
                backgroundUrl: true,
            }),
            tournamentSchema.pick({
                seasonInput: true,
                competitionType: true,
                level: true,
            }),
            tournamentSchema.pick({
                categories: true,
            }),
            tournamentSchema.pick({
                venue: true,
                startDate: true,
                endDate: true,
                livestreamLinks: true,
            }),
        ],
        [tournamentSchema]
    );

    const steps: StepItem[] = useMemo(
        () => [
            { id: STEP_IDS[0], label: t('createTournament.steps.basics'), shortLabel: t('createTournament.steps.basics') },
            { id: STEP_IDS[1], label: t('createTournament.steps.format'), shortLabel: t('createTournament.steps.format') },
            { id: STEP_IDS[2], label: t('createTournament.steps.categories'), shortLabel: t('createTournament.steps.categories') },
            { id: STEP_IDS[3], label: t('createTournament.steps.logistics'), shortLabel: t('createTournament.steps.logistics') },
            { id: STEP_IDS[4], label: t('createTournament.steps.review'), shortLabel: t('createTournament.steps.review') },
        ],
        [t]
    );

    const {
        register,
        handleSubmit,
        setValue,
        watch,
        getValues,
        trigger,
        setFocus,
        control,
        formState: { errors },
    } = useForm<TournamentFormData>({
        resolver: zodResolver(tournamentSchema),
        shouldUnregister: false,
        defaultValues: {
            name: '',
            organiserOrgId: '',
            seasonInput: '',
            competitionType: 'LEAGUE',
            level: 'CLUB',
            venue: '',
            startDate: '',
            endDate: '',
            categories: [],
            logoUrl: '',
            bannerUrl: '',
            backgroundUrl: '',
            livestreamLinks: [],
        },
    });

    const watchedValues = watch();
    const categories = watchedValues.categories || [];

    // Re-validate fields that currently have an error as the user edits them so red messages clear immediately
    const errorsRef = useRef(errors);
    errorsRef.current = errors;

    useEffect(() => {
        const subscription = watch((_values, { name }) => {
            if (!name) return;
            const topField = name.split('.')[0] as keyof TournamentFormData;
            if (errorsRef.current[topField]) {
                void trigger(topField);
            }
        });
        return () => subscription.unsubscribe();
    }, [watch, trigger]);

    const isStepValid = useCallback(
        (stepIndex: number, values: TournamentFormData): boolean => {
            const schema = stepSchemas[stepIndex];
            if (!schema) return true;
            return schema.safeParse(values).success;
        },
        [stepSchemas]
    );

    const getFirstInvalidStepIndex = useCallback(
        (values: TournamentFormData): number => {
            for (let i = 0; i < stepSchemas.length; i++) {
                if (!stepSchemas[i].safeParse(values).success) {
                    return i;
                }
            }
            return REVIEW_STEP_INDEX;
        },
        [stepSchemas]
    );

    // Derive current step from ?step=1..5, falling back to the first invalid step when invalid or skipped ahead
    const rawStepParam = searchParams.get('step');
    const firstInvalidStepIndex = getFirstInvalidStepIndex(watchedValues);

    const { currentStep, needsUrlNormalise } = useMemo(() => {
        if (rawStepParam === null) {
            return { currentStep: 0, needsUrlNormalise: false };
        }
        const parsed = Number(rawStepParam);
        const isValidParam =
            Number.isInteger(parsed) && parsed >= 1 && parsed <= STEP_IDS.length;
        if (!isValidParam) {
            return { currentStep: firstInvalidStepIndex, needsUrlNormalise: true };
        }
        const requestedIndex = parsed - 1;
        if (requestedIndex > firstInvalidStepIndex) {
            return { currentStep: firstInvalidStepIndex, needsUrlNormalise: true };
        }
        return { currentStep: requestedIndex, needsUrlNormalise: false };
    }, [rawStepParam, firstInvalidStepIndex]);

    useEffect(() => {
        if (!needsUrlNormalise) return;
        const nextParams = new URLSearchParams(searchParams);
        nextParams.set('step', String(currentStep + 1));
        setSearchParams(nextParams, { replace: true });
    }, [needsUrlNormalise, currentStep, searchParams, setSearchParams]);

    // Detect when the sticky Stepper bar reaches its sticky top offset against the viewport
    useEffect(() => {
        const sentinel = sentinelRef.current;
        const stickyBar = stickyBarRef.current;
        if (!sentinel || !stickyBar || typeof IntersectionObserver === 'undefined') return;

        let observer: IntersectionObserver | null = null;
        let lastTopPx: number | null = null;

        const attach = () => {
            const topPx = Math.ceil(parseFloat(window.getComputedStyle(stickyBar).top) || 0);
            if (topPx === lastTopPx && observer) return;
            lastTopPx = topPx;
            observer?.disconnect();
            observer = new IntersectionObserver(
                ([entry]) => {
                    setIsStuck(!entry.isIntersecting);
                },
                {
                    root: null,
                    rootMargin: `-${topPx}px 0px 0px 0px`,
                    threshold: 0,
                }
            );
            observer.observe(sentinel);
        };

        attach();

        const mq = window.matchMedia?.('(min-width: 1024px)');
        mq?.addEventListener('change', attach);

        const styleObserver =
            typeof MutationObserver !== 'undefined'
                ? new MutationObserver(attach)
                : null;
        styleObserver?.observe(document.body, {
            attributes: true,
            attributeFilter: ['style'],
        });

        return () => {
            observer?.disconnect();
            mq?.removeEventListener('change', attach);
            styleObserver?.disconnect();
        };
    }, []);

    // Scroll to the top of the step (just below the sticky bar) and announce step changes for screen readers
    const prevStepRef = useRef<number>(currentStep);
    useEffect(() => {
        if (prevStepRef.current === currentStep) return;
        prevStepRef.current = currentStep;

        const prefersReducedMotion =
            typeof window !== 'undefined' &&
            window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
        const target = formCardRef.current ?? sentinelRef.current;
        target?.scrollIntoView({
            behavior: prefersReducedMotion ? 'auto' : 'smooth',
            block: 'start',
        });

        setStepAnnouncement(
            t('createTournament.stepAnnouncement', {
                current: currentStep + 1,
                total: steps.length,
                label: steps[currentStep]?.label ?? '',
            })
        );
    }, [currentStep, steps, t]);

    useEffect(() => {
        const loadData = async () => {
            try {
                const [orgsRes, seasonsRes] = await Promise.all([
                    fetchOrganisations(),
                    getSeasons(),
                ]);
                setOrganisations(orgsRes);
                setSeasons(seasonsRes);
            } catch (error) {
                console.error('Failed to load initial data', error);
                showToast.error(t('createTournament.toast.loadError'));
            }
        };
        loadData();
    }, [t]);

    const goToStep = useCallback(
        (targetIndex: number, replace = false) => {
            const clamped = Math.max(0, Math.min(REVIEW_STEP_INDEX, targetIndex));
            const nextParams = new URLSearchParams(searchParams);
            nextParams.set('step', String(clamped + 1));
            setSearchParams(nextParams, { replace });
        },
        [searchParams, setSearchParams]
    );

    const validateAndFocusStep = useCallback(
        async (stepIndex: number): Promise<boolean> => {
            const fields = STEP_FIELDS[stepIndex];
            if (fields.length === 0) return true;

            const isValid = await trigger(fields);
            if (isValid) return true;

            const parsed = tournamentSchema.safeParse(getValues());
            const invalidSet = new Set<string>();
            if (!parsed.success) {
                for (const issue of parsed.error.issues) {
                    const topKey = issue.path[0];
                    if (typeof topKey === 'string') {
                        invalidSet.add(topKey);
                    }
                }
            }

            const firstInvalid = fields.find((f) => invalidSet.has(f)) ?? fields[0];
            if (firstInvalid) {
                setFocus(firstInvalid);
                requestAnimationFrame(() => {
                    const el = document.getElementById(`field-${firstInvalid}`);
                    if (!el) return;
                    if (el.tagName === 'BUTTON' || el.tagName === 'INPUT') {
                        if (document.activeElement !== el) {
                            el.focus();
                        }
                    } else {
                        const focusable = el.querySelector<HTMLElement>(
                            'input[type="url"], input, button, select, textarea'
                        );
                        focusable?.focus();
                    }
                });
            }
            return false;
        },
        [trigger, tournamentSchema, getValues, setFocus]
    );

    const completedSteps = useMemo(() => {
        const done = new Set<string>();
        for (let i = 0; i < REVIEW_STEP_INDEX; i++) {
            const id = STEP_IDS[i];
            if (
                i !== currentStep &&
                (i < currentStep || passedSteps.has(id)) &&
                isStepValid(i, watchedValues)
            ) {
                done.add(id);
            }
        }
        return done;
    }, [currentStep, passedSteps, isStepValid, watchedValues]);

    const handleStepClick = async (targetIndex: number) => {
        if (targetIndex === currentStep) return;
        if (targetIndex < currentStep) {
            goToStep(targetIndex);
            return;
        }
        const ok = await validateAndFocusStep(currentStep);
        if (!ok) return;
        setPassedSteps((prev) => {
            const next = new Set(prev);
            next.add(STEP_IDS[currentStep]);
            return next;
        });
        goToStep(targetIndex);
    };

    const handleBack = () => {
        if (currentStep > 0) {
            goToStep(currentStep - 1, true);
        }
    };

    const addCategory = () => {
        if (!newCategory.name) return;

        const currentCategories = watch('categories') || [];
        setValue('categories', [...currentCategories, { ...newCategory }]);

        setNewCategory({ name: '', gender: 'MALE', minYear: undefined, maxYear: undefined });
    };

    const removeCategory = (index: number) => {
        const currentCategories = watch('categories') || [];
        setValue(
            'categories',
            currentCategories.filter((_, i) => i !== index)
        );
    };

    const addVenueInput = () => {
        setVenuesList((prev) => [...prev, '']);
    };

    const updateVenueInput = (index: number, val: string) => {
        setVenuesList((prev) => {
            const next = [...prev];
            next[index] = val;
            return next;
        });
    };

    const removeVenueInput = (index: number) => {
        if (venuesList.length <= 1) return;
        setVenuesList((prev) => prev.filter((_, i) => i !== index));
    };

    const onSubmit = async (data: TournamentFormData) => {
        setLoading(true);
        try {
            const isUuid =
                /^[0-9a-fA-F]{8}\b-[0-9a-fA-F]{4}\b-[0-9a-fA-F]{4}\b-[0-9a-fA-F]{4}\b-[0-9a-fA-F]{12}$/.test(
                    data.seasonInput
                );

            const filteredVenues = venuesList.map((v) => v.trim()).filter(Boolean);
            const venuesPayload =
                filteredVenues.length > 0
                    ? filteredVenues.map((name, idx) => ({ name, displayOrder: idx }))
                    : [{ name: data.venue.trim(), displayOrder: 0 }];

            const payload = {
                ...data,
                seasonId: isUuid ? data.seasonInput : undefined,
                seasonName: !isUuid ? data.seasonInput : undefined,
                venues: venuesPayload,
            };

            const response = await createTournament(payload);
            showToast.success(t('createTournament.toast.createSuccess'));
            navigate(`/dashboard/tournaments/${response.data.slug || response.data.id}`);
        } catch (error: any) {
            console.error('Failed to create tournament', error);
            showToast.error(
                error?.response?.data?.message || t('createTournament.toast.createError')
            );
        } finally {
            setLoading(false);
        }
    };

    const handleNextOrCreate = async () => {
        if (currentStep === REVIEW_STEP_INDEX) {
            await handleSubmit(onSubmit)();
            return;
        }
        const ok = await validateAndFocusStep(currentStep);
        if (!ok) return;
        setPassedSteps((prev) => {
            const next = new Set(prev);
            next.add(STEP_IDS[currentStep]);
            return next;
        });
        goToStep(currentStep + 1);
    };

    const handleFormKeyDown = (e: React.KeyboardEvent<HTMLFormElement>) => {
        if (e.key === 'Enter' && (e.target as HTMLElement)?.tagName === 'INPUT') {
            e.preventDefault();
        }
    };

    const organiserName =
        organisations.find((org) => org.id === watchedValues.organiserOrgId)?.name || '—';

    const seasonLabel =
        seasons.find((s) => s.id === watchedValues.seasonInput)?.name ||
        watchedValues.seasonInput ||
        '—';

    const reviewVenues = useMemo(() => {
        const filtered = venuesList.map((v) => v.trim()).filter(Boolean);
        if (filtered.length > 0) return filtered;
        return watchedValues.venue?.trim() ? [watchedValues.venue.trim()] : [];
    }, [venuesList, watchedValues.venue]);

    const reviewLivestreams = useMemo(
        () => (watchedValues.livestreamLinks ?? []).filter((link) => link.url.trim().length > 0),
        [watchedValues.livestreamLinks]
    );

    return (
        <div className="space-y-6 animate-in fade-in duration-500">
            <div className="flex items-center gap-4">
                <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => navigate('/dashboard/tournaments')}
                    aria-label={t('createTournament.actions.back')}
                >
                    <ArrowLeft className="w-5 h-5" />
                </Button>
                <PageHeader
                    title={t('createTournament.title')}
                    description={t('createTournament.description')}
                />
            </div>

            <div className="sr-only" role="status" aria-live="polite" aria-atomic="true">
                {stepAnnouncement}
            </div>

            <div className="max-w-4xl mx-auto space-y-4">
                <div
                    ref={sentinelRef}
                    aria-hidden="true"
                    className="h-px w-full pointer-events-none"
                />

                <div
                    ref={stickyBarRef}
                    className={clsx(
                        'sticky top-[calc(var(--admin-top-chrome,0px)+0.5rem)] lg:top-4 z-20 lg-bar rounded-2xl',
                        'motion-safe:transition-all motion-safe:duration-200 motion-reduce:transition-none',
                        isStuck
                            ? 'pt-0.5 pb-1.5 px-3 sm:py-2 sm:px-4 shadow-md'
                            : 'py-2.5 px-3 sm:py-4 sm:px-6 !shadow-none'
                    )}
                >
                    <Stepper
                        steps={steps}
                        currentIndex={currentStep}
                        completed={completedSteps}
                        orientation="auto"
                        compact={isStuck}
                        onStepClick={handleStepClick}
                        ariaLabel={t('createTournament.stepperAriaLabel')}
                    />
                </div>

                <GlassCard
                    ref={formCardRef}
                    className="p-4 sm:p-6 md:p-8 scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)]"
                >
                    <form
                        onSubmit={(e) => e.preventDefault()}
                        onKeyDown={handleFormKeyDown}
                        className="space-y-8 [&_input]:scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)] [&_button]:scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)] [&_select]:scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)] [&_textarea]:scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)]"
                        noValidate
                    >
                    {/* Step 1: Basics */}
                    {currentStep === 0 && (
                        <div className="space-y-6">
                            <h3 className="text-xs font-semibold text-navy dark:text-navy-tint uppercase tracking-wider">
                                {t('createTournament.sections.basics')}
                            </h3>
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                                <div className="col-span-1 md:col-span-2">
                                    <Input
                                        label={t('createTournament.fields.name')}
                                        placeholder={t('createTournament.fields.namePlaceholder')}
                                        {...register('name')}
                                        error={errors.name?.message}
                                        required
                                    />
                                </div>

                                <div className="col-span-1 md:col-span-2">
                                    <Controller
                                        name="organiserOrgId"
                                        control={control}
                                        render={({ field }) => (
                                            <SearchableSelect
                                                id="field-organiserOrgId"
                                                label={t('createTournament.fields.organiser')}
                                                required
                                                placeholder={t(
                                                    'createTournament.fields.organiserPlaceholder'
                                                )}
                                                value={field.value}
                                                onChange={field.onChange}
                                                options={organisations.map((org) => ({
                                                    value: org.id,
                                                    label: org.name,
                                                }))}
                                                error={errors.organiserOrgId?.message}
                                            />
                                        )}
                                    />
                                </div>

                                <div className="col-span-1 md:col-span-2">
                                    <label className="block text-sm font-medium text-content-secondary mb-1">
                                        {t('createTournament.fields.logo')}
                                    </label>
                                    <div className="w-[200px] max-w-full">
                                        <ImageUpload
                                            value={watch('logoUrl')}
                                            onChange={(url) => setValue('logoUrl', url)}
                                            purpose="logo"
                                        />
                                    </div>
                                </div>

                                <div className="col-span-1 md:col-span-2">
                                    <label className="block text-sm font-medium text-content-secondary mb-1">
                                        {t('createTournament.fields.banner')}
                                    </label>
                                    <ImageUpload
                                        value={watch('bannerUrl')}
                                        onChange={(url) => setValue('bannerUrl', url)}
                                        aspectRatio="banner"
                                    />
                                </div>

                                <div className="col-span-1 md:col-span-2">
                                    <label className="block text-sm font-medium text-content-secondary mb-1">
                                        {t('createTournament.fields.background')}
                                    </label>
                                    <ImageUpload
                                        value={watch('backgroundUrl')}
                                        onChange={(url) => setValue('backgroundUrl', url)}
                                        aspectRatio="video"
                                    />
                                </div>
                            </div>
                        </div>
                    )}

                    {/* Step 2: Competition Format */}
                    {currentStep === 1 && (
                        <div className="space-y-6">
                            <h3 className="text-xs font-semibold text-navy dark:text-navy-tint uppercase tracking-wider">
                                {t('createTournament.sections.format')}
                            </h3>
                            <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
                                <div>
                                    <Controller
                                        name="seasonInput"
                                        control={control}
                                        render={({ field }) => (
                                            <SearchableSelect
                                                id="field-seasonInput"
                                                label={t('createTournament.fields.season')}
                                                placeholder={t(
                                                    'createTournament.fields.seasonPlaceholder'
                                                )}
                                                value={field.value}
                                                onChange={field.onChange}
                                                options={seasons.map((s) => ({
                                                    value: s.id,
                                                    label: s.name,
                                                }))}
                                                creatable
                                                error={errors.seasonInput?.message}
                                                required
                                            />
                                        )}
                                    />
                                </div>
                                <div>
                                    <Controller
                                        name="competitionType"
                                        control={control}
                                        render={({ field }) => (
                                            <SearchableSelect
                                                id="field-competitionType"
                                                label={t('createTournament.fields.competitionType')}
                                                value={field.value}
                                                onChange={field.onChange}
                                                options={['LEAGUE', 'KNOCKOUT', 'GROUP_KNOCKOUT'].map(
                                                    (value) => ({
                                                        value,
                                                        label: formatCompetitionType(value, t),
                                                    })
                                                )}
                                            />
                                        )}
                                    />
                                </div>
                                <div>
                                    <Controller
                                        name="level"
                                        control={control}
                                        render={({ field }) => (
                                            <SearchableSelect
                                                id="field-level"
                                                label={t('createTournament.fields.level')}
                                                value={field.value}
                                                onChange={field.onChange}
                                                options={[
                                                    'INTERNATIONAL',
                                                    'CONTINENTAL',
                                                    'NATIONAL',
                                                    'STATE',
                                                    'DIVISION',
                                                    'CLUB',
                                                    'SCHOOL',
                                                ].map((value) => ({
                                                    value,
                                                    label: formatTournamentLevel(value, t),
                                                }))}
                                            />
                                        )}
                                    />
                                </div>
                            </div>
                        </div>
                    )}

                    {/* Step 3: Categories */}
                    {currentStep === 2 && (
                        <div className="space-y-4">
                            <h3 className="text-xs font-semibold text-navy dark:text-navy-tint uppercase tracking-wider">
                                {t('createTournament.sections.categories')}
                            </h3>

                            {categories.length > 0 && (
                                <div className="space-y-3">
                                    {categories.map((cat, idx) => (
                                        <div
                                            key={idx}
                                            className="flex items-center justify-between p-3 rounded-lg bg-surface-sunken border border-line-subtle"
                                        >
                                            <div>
                                                <span className="font-medium text-content-primary">
                                                    {cat.name}
                                                </span>
                                                <div className="text-xs text-content-secondary mt-0.5">
                                                    {(() => {
                                                        const sd = watch('startDate');
                                                        const refYear = sd
                                                            ? new Date(sd).getFullYear()
                                                            : new Date().getFullYear();
                                                        const minAgeVal = cat.maxYear
                                                            ? refYear - cat.maxYear
                                                            : null;
                                                        const maxAgeVal = cat.minYear
                                                            ? refYear - cat.minYear
                                                            : null;

                                                        let ageText = '';
                                                        if (
                                                            minAgeVal !== null &&
                                                            maxAgeVal !== null
                                                        ) {
                                                            ageText = `(Age ${minAgeVal}-${maxAgeVal})`;
                                                        } else if (minAgeVal !== null) {
                                                            ageText = `(Age ${minAgeVal}+)`;
                                                        } else if (maxAgeVal !== null) {
                                                            ageText = `(Age U${maxAgeVal})`;
                                                        }

                                                        return (
                                                            <span>
                                                                {formatGender(cat.gender)} •{' '}
                                                                {cat.minYear
                                                                    ? `Born after ${cat.minYear}`
                                                                    : ''}{' '}
                                                                {cat.maxYear
                                                                    ? `Before ${cat.maxYear}`
                                                                    : ''}{' '}
                                                                {ageText}
                                                            </span>
                                                        );
                                                    })()}
                                                </div>
                                            </div>
                                            <button
                                                type="button"
                                                onClick={() => removeCategory(idx)}
                                                className="text-crimson dark:text-crimson-tint p-2 rounded-lg hover:bg-surface-sunken min-w-[44px] min-h-[44px] flex items-center justify-center"
                                                aria-label={t(
                                                    'createTournament.actions.removeCategory'
                                                )}
                                            >
                                                <Trash className="w-4 h-4" />
                                            </button>
                                        </div>
                                    ))}
                                </div>
                            )}

                            <div className="grid grid-cols-12 gap-3 items-end bg-surface-sunken p-4 rounded-xl border border-line-subtle">
                                <div className="col-span-12 md:col-span-4">
                                    <label className="text-xs text-content-secondary mb-1 block">
                                        {t('createTournament.fields.categoryName')}
                                    </label>
                                    <Input
                                        value={newCategory.name}
                                        onChange={(e) =>
                                            setNewCategory((prev) => ({
                                                ...prev,
                                                name: e.target.value,
                                            }))
                                        }
                                        placeholder={t(
                                            'createTournament.fields.categoryNamePlaceholder'
                                        )}
                                        className="h-9 text-sm"
                                    />
                                </div>
                                <div className="col-span-12 md:col-span-3">
                                    <SearchableSelect
                                        label={t('createTournament.fields.gender')}
                                        value={newCategory.gender}
                                        onChange={(value) =>
                                            setNewCategory((prev) => ({
                                                ...prev,
                                                gender: value as string,
                                            }))
                                        }
                                        options={[
                                            { value: 'MALE', label: 'Male' },
                                            { value: 'FEMALE', label: 'Female' },
                                            { value: 'MIXED', label: 'Mixed' },
                                        ]}
                                        className="h-full"
                                    />
                                </div>
                                <div className="col-span-5 md:col-span-2">
                                    <div className="flex justify-between items-center mb-1">
                                        <label className="text-xs text-content-secondary block">
                                            {t('createTournament.fields.minYear')}
                                        </label>
                                        {newCategory.minYear && (
                                            <span className="text-xs text-navy dark:text-navy-tint">
                                                {(() => {
                                                    const sd = watch('startDate');
                                                    const refYear = sd
                                                        ? new Date(sd).getFullYear()
                                                        : new Date().getFullYear();
                                                    return `Age ${refYear - newCategory.minYear}`;
                                                })()}
                                            </span>
                                        )}
                                    </div>
                                    <Input
                                        type="number"
                                        inputMode="numeric"
                                        value={newCategory.minYear || ''}
                                        onChange={(e) =>
                                            setNewCategory((prev) => ({
                                                ...prev,
                                                minYear: e.target.value
                                                    ? parseInt(e.target.value)
                                                    : undefined,
                                            }))
                                        }
                                        placeholder="e.g. 2008"
                                        className="h-9 text-sm"
                                    />
                                </div>
                                <div className="col-span-5 md:col-span-2">
                                    <div className="flex justify-between items-center mb-1">
                                        <label className="text-xs text-content-secondary block">
                                            {t('createTournament.fields.maxYear')}
                                        </label>
                                        {newCategory.maxYear && (
                                            <span className="text-xs text-navy dark:text-navy-tint">
                                                {(() => {
                                                    const sd = watch('startDate');
                                                    const refYear = sd
                                                        ? new Date(sd).getFullYear()
                                                        : new Date().getFullYear();
                                                    return `Age ${refYear - newCategory.maxYear}`;
                                                })()}
                                            </span>
                                        )}
                                    </div>
                                    <Input
                                        type="number"
                                        inputMode="numeric"
                                        value={newCategory.maxYear || ''}
                                        onChange={(e) =>
                                            setNewCategory((prev) => ({
                                                ...prev,
                                                maxYear: e.target.value
                                                    ? parseInt(e.target.value)
                                                    : undefined,
                                            }))
                                        }
                                        placeholder="e.g. 2006"
                                        className="h-9 text-sm"
                                    />
                                </div>
                                <div className="col-span-2 md:col-span-1">
                                    <Button
                                        type="button"
                                        variant="primary"
                                        onClick={addCategory}
                                        aria-label={t('createTournament.actions.addCategory')}
                                        className="w-full h-9 p-0 flex items-center justify-center"
                                    >
                                        <Plus className="w-4 h-4" />
                                    </Button>
                                </div>
                            </div>
                        </div>
                    )}

                    {/* Step 4: Logistics */}
                    {currentStep === 3 && (
                        <div className="space-y-6">
                            <h3 className="text-xs font-semibold text-navy dark:text-navy-tint uppercase tracking-wider">
                                {t('createTournament.sections.logistics')}
                            </h3>
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                                <div className="col-span-1 md:col-span-2">
                                    <Input
                                        label={t('createTournament.fields.venue')}
                                        placeholder={t('createTournament.fields.venuePlaceholder')}
                                        {...register('venue')}
                                        error={errors.venue?.message}
                                        required
                                    />
                                </div>

                                {/* Tournament Match Venues Registry */}
                                <div className="col-span-1 md:col-span-2 space-y-3 bg-surface-sunken p-4 rounded-xl border border-line-subtle">
                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                        <div>
                                            <label className="text-sm font-semibold text-content-primary block">
                                                {t('createTournament.fields.matchVenues')}
                                            </label>
                                            <p className="text-xs text-content-secondary">
                                                {t('createTournament.fields.matchVenuesHint')}
                                            </p>
                                        </div>
                                        <Button
                                            type="button"
                                            variant="secondary"
                                            size="sm"
                                            onClick={addVenueInput}
                                            className="flex items-center gap-1.5 text-xs"
                                        >
                                            <Plus className="w-4 h-4" />{' '}
                                            {t('createTournament.actions.addVenue')}
                                        </Button>
                                    </div>
                                    <div className="space-y-2">
                                        {venuesList.map((v, idx) => (
                                            <div key={idx} className="flex items-center gap-2">
                                                <Input
                                                    value={v}
                                                    onChange={(e) =>
                                                        updateVenueInput(idx, e.target.value)
                                                    }
                                                    placeholder={
                                                        idx === 0
                                                            ? watch('venue') ||
                                                              t(
                                                                  'createTournament.fields.matchVenueFirstPlaceholder'
                                                              )
                                                            : t(
                                                                  'createTournament.fields.matchVenuePlaceholder',
                                                                  { number: idx + 1 }
                                                              )
                                                    }
                                                    className="h-9 text-sm flex-1"
                                                />
                                                {venuesList.length > 1 && (
                                                    <button
                                                        type="button"
                                                        onClick={() => removeVenueInput(idx)}
                                                        className="text-crimson dark:text-crimson-tint p-2 rounded-lg hover:bg-surface-card min-w-[44px] min-h-[44px] flex items-center justify-center"
                                                        aria-label={t(
                                                            'createTournament.actions.removeVenue'
                                                        )}
                                                    >
                                                        <Trash className="w-4 h-4" />
                                                    </button>
                                                )}
                                            </div>
                                        ))}
                                    </div>
                                </div>

                                <div>
                                    <Input
                                        type="date"
                                        label={t('createTournament.fields.startDate')}
                                        {...register('startDate')}
                                        error={errors.startDate?.message}
                                        required
                                    />
                                </div>
                                <div>
                                    <Input
                                        type="date"
                                        label={t('createTournament.fields.endDate')}
                                        {...register('endDate')}
                                        error={errors.endDate?.message}
                                        required
                                    />
                                </div>

                                <div
                                    id="field-livestreamLinks"
                                    className="col-span-1 md:col-span-2 scroll-mt-[calc(var(--admin-top-chrome,0px)+6rem)]"
                                >
                                    <Controller
                                        name="livestreamLinks"
                                        control={control}
                                        render={({ field }) => (
                                            <LivestreamLinksEditor
                                                value={field.value ?? []}
                                                onChange={field.onChange}
                                                error={
                                                    errors.livestreamLinks?.message ??
                                                    errors.livestreamLinks?.root?.message
                                                }
                                            />
                                        )}
                                    />
                                </div>
                            </div>
                        </div>
                    )}

                    {/* Step 5: Review */}
                    {currentStep === REVIEW_STEP_INDEX && (
                        <div className="space-y-6">
                            <div>
                                <h3 className="text-base font-semibold text-content-primary">
                                    {t('createTournament.sections.review')}
                                </h3>
                                <p className="text-sm text-content-secondary mt-1">
                                    {t('createTournament.sections.reviewHint')}
                                </p>
                            </div>

                            {/* Basics Summary */}
                            <section className="rounded-xl bg-surface-sunken border border-line-subtle p-4 space-y-3">
                                <div className="flex items-center justify-between gap-2">
                                    <h4 className="text-xs font-semibold uppercase tracking-wider text-navy dark:text-navy-tint">
                                        {t('createTournament.sections.basics')}
                                    </h4>
                                    <Button
                                        type="button"
                                        variant="ghost"
                                        size="sm"
                                        onClick={() => goToStep(0)}
                                        className="gap-1.5 text-navy dark:text-navy-tint"
                                    >
                                        <PencilSimple className="w-4 h-4" />
                                        {t('createTournament.actions.edit')}
                                    </Button>
                                </div>
                                <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-3 text-sm">
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.name')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 break-words">
                                            {watchedValues.name || '—'}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.organiser')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 break-words">
                                            {organiserName}
                                        </dd>
                                    </div>
                                    <div className="sm:col-span-2">
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.branding')}
                                        </dt>
                                        <dd className="text-content-primary mt-1">
                                            {watchedValues.logoUrl ||
                                            watchedValues.bannerUrl ||
                                            watchedValues.backgroundUrl ? (
                                                <div className="flex flex-wrap gap-3 text-xs">
                                                    {watchedValues.logoUrl && (
                                                        <span className="px-2.5 py-1 rounded-md bg-surface-card border border-line-subtle">
                                                            {t('createTournament.fields.logo')}:{' '}
                                                            {t('createTournament.review.uploaded')}
                                                        </span>
                                                    )}
                                                    {watchedValues.bannerUrl && (
                                                        <span className="px-2.5 py-1 rounded-md bg-surface-card border border-line-subtle">
                                                            {t('createTournament.fields.banner')}:{' '}
                                                            {t('createTournament.review.uploaded')}
                                                        </span>
                                                    )}
                                                    {watchedValues.backgroundUrl && (
                                                        <span className="px-2.5 py-1 rounded-md bg-surface-card border border-line-subtle">
                                                            {t(
                                                                'createTournament.fields.background'
                                                            )}
                                                            :{' '}
                                                            {t('createTournament.review.uploaded')}
                                                        </span>
                                                    )}
                                                </div>
                                            ) : (
                                                <span className="text-content-secondary">
                                                    {t('createTournament.review.noBranding')}
                                                </span>
                                            )}
                                        </dd>
                                    </div>
                                </dl>
                            </section>

                            {/* Format Summary */}
                            <section className="rounded-xl bg-surface-sunken border border-line-subtle p-4 space-y-3">
                                <div className="flex items-center justify-between gap-2">
                                    <h4 className="text-xs font-semibold uppercase tracking-wider text-navy dark:text-navy-tint">
                                        {t('createTournament.sections.format')}
                                    </h4>
                                    <Button
                                        type="button"
                                        variant="ghost"
                                        size="sm"
                                        onClick={() => goToStep(1)}
                                        className="gap-1.5 text-navy dark:text-navy-tint"
                                    >
                                        <PencilSimple className="w-4 h-4" />
                                        {t('createTournament.actions.edit')}
                                    </Button>
                                </div>
                                <dl className="grid grid-cols-1 sm:grid-cols-3 gap-x-6 gap-y-3 text-sm">
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.season')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 break-words">
                                            {seasonLabel}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.competitionType')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5">
                                            {formatCompetitionType(
                                                watchedValues.competitionType,
                                                t
                                            ) || '—'}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.level')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5">
                                            {formatTournamentLevel(watchedValues.level, t) || '—'}
                                        </dd>
                                    </div>
                                </dl>
                            </section>

                            {/* Categories Summary */}
                            <section className="rounded-xl bg-surface-sunken border border-line-subtle p-4 space-y-3">
                                <div className="flex items-center justify-between gap-2">
                                    <h4 className="text-xs font-semibold uppercase tracking-wider text-navy dark:text-navy-tint">
                                        {t('createTournament.sections.categories')}
                                    </h4>
                                    <Button
                                        type="button"
                                        variant="ghost"
                                        size="sm"
                                        onClick={() => goToStep(2)}
                                        className="gap-1.5 text-navy dark:text-navy-tint"
                                    >
                                        <PencilSimple className="w-4 h-4" />
                                        {t('createTournament.actions.edit')}
                                    </Button>
                                </div>
                                {categories.length > 0 ? (
                                    <ul className="space-y-2 text-sm">
                                        {categories.map((cat, idx) => (
                                            <li
                                                key={idx}
                                                className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-surface-card border border-line-subtle px-3 py-2"
                                            >
                                                <span className="font-medium text-content-primary">
                                                    {cat.name}
                                                </span>
                                                <span className="text-xs text-content-secondary">
                                                    {formatGender(cat.gender)}
                                                    {cat.minYear ? ` • ${cat.minYear}+` : ''}
                                                    {cat.maxYear ? ` • ≤${cat.maxYear}` : ''}
                                                </span>
                                            </li>
                                        ))}
                                    </ul>
                                ) : (
                                    <p className="text-sm text-content-secondary">
                                        {t('createTournament.review.noCategories')}
                                    </p>
                                )}
                            </section>

                            {/* Logistics Summary */}
                            <section className="rounded-xl bg-surface-sunken border border-line-subtle p-4 space-y-3">
                                <div className="flex items-center justify-between gap-2">
                                    <h4 className="text-xs font-semibold uppercase tracking-wider text-navy dark:text-navy-tint">
                                        {t('createTournament.sections.logistics')}
                                    </h4>
                                    <Button
                                        type="button"
                                        variant="ghost"
                                        size="sm"
                                        onClick={() => goToStep(3)}
                                        className="gap-1.5 text-navy dark:text-navy-tint"
                                    >
                                        <PencilSimple className="w-4 h-4" />
                                        {t('createTournament.actions.edit')}
                                    </Button>
                                </div>
                                <dl className="grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-3 text-sm">
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.venue')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 break-words">
                                            {watchedValues.venue || '—'}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.dates')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 tabular-nums">
                                            {formatDisplayDate(
                                                watchedValues.startDate,
                                                i18n.language
                                            )}{' '}
                                            –{' '}
                                            {formatDisplayDate(
                                                watchedValues.endDate,
                                                i18n.language
                                            )}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.matchVenues')}
                                        </dt>
                                        <dd className="font-medium text-content-primary mt-0.5 break-words">
                                            {reviewVenues.length > 0
                                                ? reviewVenues.join(', ')
                                                : '—'}
                                        </dd>
                                    </div>
                                    <div>
                                        <dt className="text-xs text-content-secondary">
                                            {t('createTournament.fields.livestreamLinks')}
                                        </dt>
                                        <dd className="text-content-primary mt-0.5">
                                            {reviewLivestreams.length > 0 ? (
                                                <ul className="space-y-1 text-xs">
                                                    {reviewLivestreams.map((link, idx) => (
                                                        <li key={idx} className="break-all">
                                                            {link.label ? `${link.label}: ` : ''}
                                                            <span className="text-navy dark:text-navy-tint">
                                                                {link.url}
                                                            </span>
                                                        </li>
                                                    ))}
                                                </ul>
                                            ) : (
                                                <span className="text-content-secondary">
                                                    {t('createTournament.review.noLivestreams')}
                                                </span>
                                            )}
                                        </dd>
                                    </div>
                                </dl>
                            </section>
                        </div>
                    )}

                    <StepperFooter
                        onCancel={() => navigate('/dashboard/tournaments')}
                        onBack={handleBack}
                        onNext={handleNextOrCreate}
                        canGoBack={currentStep > 0}
                        canGoNext={!loading}
                        isLastStep={currentStep === REVIEW_STEP_INDEX}
                        cancelLabel={t('createTournament.actions.cancel')}
                        backLabel={t('createTournament.actions.back')}
                        nextLabel={t('createTournament.actions.next')}
                        finishLabel={t('createTournament.actions.create')}
                        isLoading={loading}
                    />
                    </form>
                </GlassCard>
            </div>
        </div>
    );
};
