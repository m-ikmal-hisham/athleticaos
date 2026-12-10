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

export interface TourStep {
    id: string;
    anchor?: string;
    anchorMobile?: string | ((ctx: TourRuntimeContext) => string | undefined);
    route?: string | ((ctx: TourRuntimeContext) => string | null);
    titleKey: string;
    bodyKey: string;
    roles?: string[];
    when?: (ctx: TourRuntimeContext) => boolean;
    placement?: TourPlacement;
}

export interface TourDefinition {
    id: TourId;
    titleKey: string;
    steps: TourStep[];
}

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
