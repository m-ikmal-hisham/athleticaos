// ============================================
// Authentication Types
// ============================================

export interface User {
    id: string;
    email: string;
    firstName: string;
    lastName: string;
    phone?: string;
    roles: string[];
    organisationId?: string;
    organisationName?: string;
    active: boolean;
    isActive?: boolean; // Backend returns isActive
    status?: string;
    inviteStatus?: string | null;
    createdAt?: string;
    updatedAt?: string;
    // Address fields
    addressLine1?: string;
    addressLine2?: string;
    city?: string;
    postcode?: string;
    state?: string;
    country?: string;
    stateCode?: string;
    countryCode?: string;
    address?: string; // Legacy
}

export interface LoginRequest {
    email: string;
    password: string;
}

export interface RegisterRequest {
    firstName: string;
    lastName: string;
    email: string;
    password: string;
    roles: string[];
    organisationId?: string;
}

export interface AuthResponse {
    token: string;
    user: User;
}

export interface AuthFeaturesResponse {
    accountEmails: boolean;
}

export interface InviteDetailsResponse {
    email: string;
    firstName: string;
    organisationName?: string;
}

export interface AcceptInviteRequest {
    token: string;
    newPassword: string;
}

export interface ForgotPasswordRequest {
    email: string;
}

export interface ResetPasswordWithTokenRequest {
    token: string;
    newPassword: string;
}

// ============================================
// Organisation Types
// ============================================

export enum OrgType {
    UNION = 'UNION',
    CLUB = 'CLUB',
    SCHOOL = 'SCHOOL',
    IPT = 'IPT',
    DISTRICT = 'DISTRICT',
}

export interface Organisation {
    id: string;
    name: string;
    orgType: OrgType;
    parentOrgId?: string;
    primaryColor?: string;
    secondaryColor?: string;
    logoUrl?: string;
    createdAt: string;
    updatedAt: string;
}

export interface OrganisationCreateRequest {
    name: string;
    orgType: OrgType;
    parentOrgId?: string;
    primaryColor?: string;
    secondaryColor?: string;
    logoUrl?: string;
}

// ============================================
// Team Types
// ============================================

export enum TeamCategory {
    MEN = 'MEN',
    WOMEN = 'WOMEN',
    MIXED = 'MIXED',
}

export enum AgeGroup {
    U6 = 'U6',
    U7 = 'U7',
    U8 = 'U8',
    U9 = 'U9',
    U10 = 'U10',
    U11 = 'U11',
    U12 = 'U12',
    U13 = 'U13',
    U14 = 'U14',
    U15 = 'U15',
    U16 = 'U16',
    U17 = 'U17',
    U18 = 'U18',
    U19 = 'U19',
    U20 = 'U20',
    U21 = 'U21',
    U22 = 'U22',
    U23 = 'U23',
    SENIOR = 'SENIOR',
    O35 = 'O35',
    O38 = 'O38',
    O40 = 'O40',
}

export enum TeamType {
    CLUB = 'CLUB',
    SCHOOL = 'SCHOOL',
    IPT = 'IPT',
    STATE = 'STATE',
    NATIONAL = 'NATIONAL',
    INVITATIONAL = 'INVITATIONAL',
}

export interface Team {
    id: string;
    organisationId: string;
    organisationName?: string;
    slug?: string;
    name: string;
    category: string;
    ageGroup: string;
    division?: string;
    state?: string;
    teamType?: TeamType | string;
    countryCode?: string;
    organisationLevel?: string;
    status: string;
    // Tournament context fields (optional)
    poolNumber?: string;
    poolSlot?: number;
    tournamentCategoryId?: string;
    logoUrl?: string;
    ownLogoUrl?: string | null;
    shortName?: string;
}

export interface TeamCreateRequest {
    organisationId: string;
    name: string;
    category: TeamCategory;
    ageGroup: AgeGroup;
    logoUrl?: string;
    shortName?: string;
    teamType?: TeamType | string;
    countryCode?: string;
}

// ============================================
// Player Types
// ============================================

export enum Gender {
    MALE = 'MALE',
    FEMALE = 'FEMALE',
}

export enum DominantSide {
    LEFT = 'LEFT',
    RIGHT = 'RIGHT',
    BOTH = 'BOTH',
}

export interface Player {
    id: string;
    registrationNo?: string | null;
    personId: string;
    slug?: string;
    // Person (PII) fields
    firstName: string;
    lastName: string;
    gender: Gender;
    dob: string;
    recordVerification?: {
        status: string;
        verifiedAt?: string;
        verifiedByName?: string;
        method?: string;
    } | null;
    nationality: string;
    email?: string;
    phone?: string;
    // Structured Address
    addressLine1?: string;
    addressLine2?: string;
    city?: string;
    postcode?: string;
    state?: string;
    country?: string;
    address?: string; // Legacy
    // Player (Rugby-specific) fields
    status: string; // ACTIVE, INACTIVE, BANNED
    dominantHand?: DominantSide;
    dominantLeg?: DominantSide;
    heightCm?: number;
    weightKg?: number;
    organisationId?: string;
    organisationName?: string;
    teamNames?: string[];
    photoUrl?: string;
    createdAt: string;
    tries?: number;
    conversions?: number;
    penalties?: number;
    dropGoals?: number;
    yellowCards?: number;
    redCards?: number;
    appearances?: number;
}

export interface TeamPlayer {
    playerId: string;
    registrationNo?: string | null;
    firstName: string;
    lastName: string;
    email: string;
    jerseyNumber?: number;
    position?: string;
    status: string;
    joinedDate: string;
    isActive: boolean;
    nationalPlayerStatus?: string;
    tries?: number;
    conversions?: number;
    penalties?: number;
    dropGoals?: number;
    yellowCards?: number;
    redCards?: number;
    appearances?: number;
}

export interface PlayerCreateRequest {
    // Person (PII) fields - required
    firstName: string;
    lastName: string;
    gender: Gender;
    dob: string;
    nationality: string;
    email: string;
    phone?: string;
    address?: string;
    confirmPossibleDuplicate?: boolean;
    // Player (Rugby-specific) fields - optional
    status?: string;
    dominantHand?: DominantSide;
    dominantLeg?: DominantSide;
    heightCm?: number;
    weightKg?: number;
    photoUrl?: string;
}

export interface PlayerUpdateRequest {
    // Person (PII) fields - all optional for updates
    firstName?: string;
    lastName?: string;
    gender?: string;
    dob?: string;
    nationality?: string;
    email?: string;
    phone?: string;
    address?: string;
    confirmPossibleDuplicate?: boolean;
    // Player (Rugby-specific) fields - all optional
    status?: string;
    dominantHand?: string;
    dominantLeg?: string;
    heightCm?: number;
    weightKg?: number;
    photoUrl?: string;
}

// ============================================
// Tournament Types
// ============================================

export enum TournamentLevel {
    INTERNATIONAL = 'INTERNATIONAL',
    CONTINENTAL = 'CONTINENTAL',
    NATIONAL = 'NATIONAL',
    STATE = 'STATE',
    DISTRICT = 'DISTRICT',
    SCHOOL = 'SCHOOL',
    CLUB = 'CLUB',
}

export enum TournamentStatus {
    DRAFT = 'Draft',
    UPCOMING = 'Upcoming', // Mapped from PUBLISHED
    ONGOING = 'Ongoing',   // Mapped from LIVE
    COMPLETED = 'Completed',
    CANCELLED = 'Cancelled',
}

export interface Tournament {
    id: string;
    slug?: string;
    organiserOrgId: string;
    name: string;
    level: TournamentLevel;
    startDate: string;
    endDate: string;
    venue: string;
    status: TournamentStatus;
    published?: boolean;
    isPublished?: boolean;
    createdAt: string;
    updatedAt: string;
    seasonId?: string;
    seasonName?: string;
    competitionType?: string;
    isAgeGrade?: boolean;
    ageGroupLabel?: string;
    categories?: TournamentCategory[];
    logoUrl?: string;
    bannerUrl?: string;
    backgroundUrl?: string;
    /** First of livestreamLinks; kept for older readers. */
    livestreamUrl?: string;
    livestreamLinks?: LivestreamLink[];
    rugbyFormat?: string;
    organiserBranding?: {
        id: string;
        name: string;
        logoUrl?: string;
    };
    venues?: TournamentVenue[];
    featured?: boolean;
    featuredOrder?: number | null;
    accessLevel?: 'MANAGE' | 'READ_ONLY';
}

export interface TournamentVenue {
    id: string;
    tournamentId: string;
    name: string;
    shortName?: string | null;
    address?: string | null;
    displayOrder: number;
    createdAt?: string;
    updatedAt?: string;
}

export interface CreateVenueRequest {
    name: string;
    shortName?: string;
    address?: string;
    displayOrder?: number;
}

export interface UpdateVenueRequest {
    name?: string;
    shortName?: string;
    address?: string;
    displayOrder?: number;
}

export interface TournamentCategory {
    id: string;
    tournamentId: string;
    name: string;
    description?: string;
    gender?: string;
    minAge?: number;
    maxAge?: number;
    minYear?: number;
    maxYear?: number;
}

export interface CreateCategoryRequest {
    name: string;
    description?: string;
    gender?: string;
    minAge?: number;
    maxAge?: number;
    minYear?: number;
    maxYear?: number;
}

export interface TournamentCreateRequest {
    organiserOrgId: string;
    name: string;
    level: TournamentLevel;
    startDate: string;
    endDate: string;
    venue: string;
    categories?: CreateCategoryRequest[];
    venues?: CreateVenueRequest[];
    logoUrl?: string;
    bannerUrl?: string;
    backgroundUrl?: string;
    /** First of livestreamLinks; kept for older readers. */
    livestreamUrl?: string;
    livestreamLinks?: LivestreamLink[];
}

export interface TournamentStatsSummary {
    totalMatches: number;
    completedMatches: number;
    totalTeams: number;
    totalPlayers: number;
    totalGoals: number;
}

export interface TournamentDashboardResponse {
    id: string;
    name: string;
    level: TournamentLevel;
    competitionType: string;
    ageGrade: boolean;
    ageGroupLabel?: string;
    startDate: string;
    endDate: string;
    venue: string;
    totalMatches: number;
    completedMatches: number;
    totalTeams: number;
    totalPlayers: number;
    status: TournamentStatus;
    stats: TournamentStatsSummary;
    seasonName?: string;
    categories?: TournamentCategory[];
}

export interface TournamentFormatConfig {
    id?: string;
    tournamentId?: string;
    categoryId?: string;
    formatType: string;
    rugbyFormat: 'XV' | 'SEVENS' | 'TENS' | 'TOUCH';
    teamCount: number;
    poolCount?: number;
    matchDurationMinutes: number;
    pointsWin?: number;
    pointsDraw?: number;
    pointsLoss?: number;
    pointsBonusTry?: number;
    pointsBonusLoss?: number;
    bonusPointsEnabled?: boolean;
    bonusTryThreshold?: number;
    bonusLosingMargin?: number;
    startersCount: number;
    maxBenchCount: number;
    includePlacementStages?: boolean;
    /** Teams per placement bracket (2/4/8/16/32). Undefined falls back to the default of 4. */
    placementBracketSize?: number;
    bufferTimeMinutes?: number;
    carnivalStartTime?: string;
    carnivalEndTime?: string;
    isOneWayMatch?: boolean;
    knockoutTieBreaker?: 'FIRST_TRY' | 'EXTRA_TIME';
    extraTimeMinutes?: number;
}

// ============================================
// Match Types
// ============================================

export interface MatchStage {
    id: string; // Changed from enum to object/interface if needed, but keeping simple for now. Actually backend returns object.
    name: string;
    stageType: string;
    categoryId?: string;
    knockout?: boolean;
}

export enum MatchStatus {
    SCHEDULED = 'SCHEDULED',
    LIVE = 'LIVE',
    ONGOING = 'ONGOING',
    COMPLETED = 'COMPLETED',
    POSTPONED = 'POSTPONED',
    CANCELLED = 'CANCELLED',
}

/** One stream a tournament or match points viewers to. */
export interface LivestreamLink {
    label?: string | null;
    url: string;
}

export interface Match {
    id: string;
    tournamentId: string;
    homeTeamId: string;
    homeTeam?: { id: string, name: string }; // Optional populated team
    awayTeamId: string;
    awayTeam?: { id: string, name: string }; // Optional populated team
    matchDate: string;
    kickOffTime: string; // Added
    venueId?: string | null;
    venueName?: string | null;
    venue?: string; // Changed from location to venue to match backend
    location?: string; // Keep for backward compat if needed
    pitch?: string;
    /** This match's own stream; overrides the tournament's links on the match page. */
    livestreamUrl?: string | null;
    matchCode?: string;
    /** Sequential number within the tournament (1, 2, 3, …) for easy identification. */
    matchNumber?: number;
    /** Calculated on read: human-readable fixture reference (e.g. D1-A01, D2-EVA-05). */
    fixtureRef?: string | null;
    stage?: MatchStage; // Changed from enum
    phase?: string;
    status: MatchStatus;
    homeScore?: number;
    awayScore?: number;
    /** How the result came about. Absent/NORMAL means played out and decided on scores. */
    resultType?: 'NORMAL' | 'WALKOVER' | 'BYE';
    /** Set only for walkovers and byes, which complete without a scoreline. */
    winnerTeamId?: string;
    /** How a level knockout match was decided: FIRST_TRY, EXTRA_TIME, DROP_KICKS, COIN_TOSS. */
    decidedBy?: 'FIRST_TRY' | 'EXTRA_TIME' | 'DROP_KICKS' | 'COIN_TOSS' | 'JOINT_WINNERS';
    dropKicksHome?: number;
    dropKicksAway?: number;
    // Admin match detail only: the backend says whether the caller may score this match.
    canWrite?: boolean;
    canDeclareJointWinners?: boolean;
    homeTeamPlaceholder?: string;
    awayTeamPlaceholder?: string;
    
    homeFromWinnerOfMatchId?: string;
    homeFromLoserOfMatchId?: string;
    awayFromWinnerOfMatchId?: string;
    awayFromLoserOfMatchId?: string;

    createdAt: string;
    updatedAt: string;
}

export interface MatchCreateRequest {
    tournamentId: string;
    homeTeamId: string;
    awayTeamId: string;
    matchDate: string;
    kickOffTime: string;
    venueId?: string | null;
    venue?: string;
    pitch?: string;
    livestreamUrl?: string;
    matchCode?: string;
    matchNumber?: number;
    phase?: string;
    stageId?: string;
    status?: MatchStatus;
    homeTeamPlaceholder?: string;
    awayTeamPlaceholder?: string;
}

export interface MatchResponse extends Match {
    homeTeamName?: string;
    awayTeamName?: string;
    homeTeamLogoUrl?: string;
    homeTeamShortName?: string;
    awayTeamLogoUrl?: string;
    awayTeamShortName?: string;
    homeTeamOrgId?: string;
    awayTeamOrgId?: string;
    tournamentName?: string;
    tournamentSlug?: string;
    homeTeamPlaceholder?: string;
    awayTeamPlaceholder?: string;
    // Lineup configuration from tournament format
    startersCount?: number;
    maxBenchCount?: number;
    matchDuration?: number;
    isOneWayMatch?: boolean;
    hasMultipleVenues?: boolean;
}

export type KnockoutTieBreaker = 'FIRST_TRY' | 'EXTRA_TIME';
export type DecidedBy = 'FIRST_TRY' | 'EXTRA_TIME' | 'DROP_KICKS' | 'COIN_TOSS' | 'JOINT_WINNERS';

export type DecideLevelKnockoutRequest = {
    method: Exclude<DecidedBy, 'JOINT_WINNERS'>;
    winnerTeamId: string;
    dropKicksHome?: number;
    dropKicksAway?: number;
} | {
    method: 'JOINT_WINNERS';
    winnerTeamId?: never;
    dropKicksHome?: never;
    dropKicksAway?: never;
};

export interface FirstTrySuggestionResponse {
    hasTryEvents: boolean;
    suggestedWinnerTeamId?: string;
    suggestedWinnerTeamName?: string;
    minute?: number;
    eventType?: string;
}

export interface TournamentStageResponse {
    id: string;
    tournamentId: string;
    name: string;
    stageType: string;
    displayOrder: number;
    groupStage: boolean;
    knockoutStage: boolean;
    roundRobin?: boolean;
    firstPlace?: number;
    categoryId?: string;
}

export interface PlacementStandingRow {
    place: number;
    teamId?: string;
    teamName?: string;
    teamShortName?: string;
    teamLogoUrl?: string;
    placeholder?: string;
    played: number;
    won: number;
    drawn: number;
    lost: number;
    pointsFor: number;
    pointsAgainst: number;
    pointsDiff: number;
    bonusPoints?: number;
    bonusPointsEnabled: boolean;
    points: number;
}

export interface PublicPlacementRoundRobin {
    stageId: string;
    stageName: string;
    categoryId?: string;
    firstPlace: number;
    matchIds: string[];
    table: PlacementStandingRow[];
}

export interface PlacementRoundRobinCreateRequest {
    name: string;
    firstPlace: number;
    teamCount: number;
    categoryId?: string;
    slots: { teamId?: string; placeholder?: string }[];
}

export interface PlacementRoundRobinSlotChangeRequest {
    oldTeamId?: string;
    oldPlaceholder?: string;
    newTeamId: string;
}

export interface PlacementRoundRobinSlotSwapRequest {
    teamId1?: string;
    placeholder1?: string;
    teamId2?: string;
    placeholder2?: string;
}

export interface TournamentStageBracket {
    stage: TournamentStageResponse;
    matches: MatchResponse[];
}

export interface BracketViewResponse {
    tournament: Tournament;
    stages: TournamentStageBracket[];
}

export interface Standings {
    poolName: string;
    teamId: string;
    teamName: string;
    teamLogoUrl?: string;
    teamShortName?: string;
    played: number;
    won: number;
    drawn: number;
    lost: number;
    pointsFor: number;
    pointsAgainst: number;
    pointsDiff: number;
    bonusPoints?: number;
    triesFor?: number;
    points: number;
    categoryId?: string;
    bonusPointsEnabled?: boolean;
    unrecordedBonusMatchCodes?: string[];
}

export type StandingsResponse = Standings;

// ============================================
// API Response Types
// ============================================

export interface ApiError {
    message: string;
    details?: string;
    status: number;
    timestamp: string;
}

export interface PaginatedResponse<T> {
    content: T[];
    totalElements: number;
    totalPages: number;
    size: number;
    number: number;
}

export enum LineupRole {
    STARTER = 'STARTER',
    BENCH = 'BENCH',
    RESERVE = 'RESERVE',
    NOT_SELECTED = 'NOT_SELECTED'
}

export interface MatchLineupSubstitution {
    minute: number;
    direction: 'OFF' | 'ON';
    otherPlayerId?: string;
    otherPlayerName?: string;
    otherJerseyNumber?: number;
}

export interface MatchLineupEntry {
    playerId: string;
    playerName: string;
    jerseyNumber?: number;
    isCaptain: boolean;
    role: LineupRole;
    orderIndex?: number;
    isStarter?: boolean;
    positionDisplay?: string;
    played?: boolean;
    substitutions?: MatchLineupSubstitution[];
}

export interface MatchRenumberRequest {
    dryRun: boolean;
}

export interface MatchRenumberChange {
    matchId: string;
    venueId?: string | null;
    venueName?: string | null;
    venue?: string;
    currentNumber?: number | null;
    newNumber: number;
}

export interface VenueBreakdown {
    venueId?: string | null;
    venueName?: string | null;
    venue: string;
    matchCount: number;
}

export interface MatchRenumberResponse {
    matchesTotal: number;
    matchesChanged: number;
    changes: MatchRenumberChange[];
    venueBreakdown: VenueBreakdown[];
}

export interface PageResponse<T> {
    items: T[];
    page: number;
    size: number;
    totalItems: number;
    totalPages: number;
    hasNext: boolean;
}

