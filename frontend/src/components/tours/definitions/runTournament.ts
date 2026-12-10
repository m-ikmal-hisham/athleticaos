import { TOUR_ANCHORS } from '@/config/tourAnchors';
import { TourDefinition, TourRuntimeContext } from '../tourTypes';

const tournamentDetailRoute = (ctx: TourRuntimeContext): string | null =>
    ctx.tournamentId ? `/dashboard/tournaments/${ctx.tournamentId}` : null;

const hasTournament = (ctx: TourRuntimeContext): boolean =>
    Boolean(ctx.tournamentId);

export const runTournamentTour: TourDefinition = {
    id: 'run-tournament',
    titleKey: 'tours.runTournament.title',
    steps: [
        {
            id: 'create',
            route: '/dashboard/tournaments',
            anchor: TOUR_ANCHORS.createTournament,
            anchorMobile: TOUR_ANCHORS.createTournament,
            roles: ['ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN'],
            titleKey: 'tours.runTournament.steps.create.title',
            bodyKey: 'tours.runTournament.steps.create.body',
            placement: 'bottom',
        },
        {
            id: 'overview',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('overview'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('overview'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.overview.title',
            bodyKey: 'tours.runTournament.steps.overview.body',
            placement: 'bottom',
        },
        {
            id: 'teams',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('teams'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('teams'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.teams.title',
            bodyKey: 'tours.runTournament.steps.teams.body',
            placement: 'bottom',
        },
        {
            id: 'format',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('format'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('format'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.format.title',
            bodyKey: 'tours.runTournament.steps.format.body',
            placement: 'bottom',
        },
        {
            id: 'matches',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('matches'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('matches'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.matches.title',
            bodyKey: 'tours.runTournament.steps.matches.body',
            placement: 'bottom',
        },
        {
            id: 'standings',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('standings'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('standings'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.standings.title',
            bodyKey: 'tours.runTournament.steps.standings.body',
            placement: 'bottom',
        },
        {
            id: 'rosters',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('rosters'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('rosters'),
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.rosters.title',
            bodyKey: 'tours.runTournament.steps.rosters.body',
            placement: 'bottom',
        },
        {
            id: 'certificates',
            route: tournamentDetailRoute,
            anchor: TOUR_ANCHORS.tournamentTab('certificates'),
            anchorMobile: TOUR_ANCHORS.tournamentTab('certificates'),
            when: (ctx) => Boolean(ctx.tournamentId && ctx.canManageTournament),
            titleKey: 'tours.runTournament.steps.certificates.title',
            bodyKey: 'tours.runTournament.steps.certificates.body',
            placement: 'bottom',
        },
        {
            id: 'finish',
            when: hasTournament,
            titleKey: 'tours.runTournament.steps.finish.title',
            bodyKey: 'tours.runTournament.steps.finish.body',
            placement: 'auto',
        },
        {
            id: 'finish-empty',
            when: (ctx) => !ctx.tournamentId,
            titleKey: 'tours.runTournament.steps.finishEmpty.title',
            bodyKey: 'tours.runTournament.steps.finishEmpty.body',
            placement: 'auto',
        },
    ],
};
