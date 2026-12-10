import { User } from '@/types';

export type TourId = 'admin-basics' | 'run-tournament';

export type TourPlacement = 'auto' | 'top' | 'bottom' | 'left' | 'right';

export interface TourRuntimeContext {
    user: User | null;
    roles: string[];
    isSuperOrOrgAdmin: boolean;
    isDesktop: boolean;
    tournamentId: string | null;
    canManageTournament: boolean;
}

/** Audience-neutral step shape shared by the admin and visitor tours. */
export interface BaseTourStep<TCtx> {
    id: string;
    anchor?: string;
    anchorMobile?: string | ((ctx: TCtx) => string | undefined);
    route?: string | ((ctx: TCtx) => string | null);
    titleKey: string;
    bodyKey: string;
    /** Optional body used below lg instead of bodyKey (e.g. when the phone anchor differs) */
    bodyKeyMobile?: string;
    roles?: string[];
    when?: (ctx: TCtx) => boolean;
    placement?: TourPlacement;
}

export interface BaseTourDefinition<TId extends string, TCtx> {
    id: TId;
    titleKey: string;
    steps: BaseTourStep<TCtx>[];
}

export type TourStep = BaseTourStep<TourRuntimeContext>;

export type TourDefinition = BaseTourDefinition<TourId, TourRuntimeContext>;

export interface TourProgress {
    completed: string[];
    dismissedWelcome: boolean;
    version: 1;
}

export interface TourContextValue {
    activeTour: TourDefinition | null;
    currentStep: TourStep | null;
    currentAnchorEl: HTMLElement | null;
    isDesktop: boolean;
    isResolvingAnchor: boolean;
    stepIndex: number;
    totalSteps: number;
    completedTourIds: string[];
    shouldShowWelcome: boolean;
    showTourTips: boolean;
    startTour: (id: TourId) => void;
    stopTour: () => void;
    next: () => void;
    back: () => void;
    skip: () => void;
    dismissWelcomeSession: () => void;
    dismissWelcomeForever: () => void;
    setShowTourTips: (show: boolean) => void;
}

/** Visitor tour (public site, signed-out only): one tour, stored without any user id. */
export type VisitorTourId = 'visitor-basics';

export interface VisitorTourRuntimeContext {
    isDesktop: boolean;
}

export type VisitorTourStep = BaseTourStep<VisitorTourRuntimeContext>;

export type VisitorTourDefinition = BaseTourDefinition<VisitorTourId, VisitorTourRuntimeContext>;

export interface VisitorTourProgress {
    completed: boolean;
    dismissedChip: boolean;
    version: 1;
}
