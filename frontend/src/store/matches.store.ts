
import { create } from "zustand";
import {
    fetchMatches,
    fetchMatchesByTournament,
    fetchMatch,
    fetchMatchEvents,
    createMatchEvent,
    deleteMatchEvent,
    updateMatch,
    deleteMatch as deleteMatchApi,
    deleteMatches as deleteMatchesApi
} from "../api/matches.api";
import { fetchPlayers } from "../api/players.api";

import { MatchResponse, MatchStatus } from "@/types";

export type MatchItem = MatchResponse; // Alias for backward compatibility or ease of migration

export interface MatchEventItem {
    id: string;
    matchId: string;
    teamId: string;
    teamName: string;
    playerId?: string | null;
    playerName?: string | null;
    relatedPlayerId?: string | null;
    relatedPlayerName?: string | null;
    playerInName?: string | null;
    secondYellow?: boolean;
    eventType: string;  // "TRY", "CONVERSION", etc.
    minute?: number | null;
    notes?: string | null;
    createdAt?: string;
    isLocked?: boolean;
}

export interface PlayerItem {
    id: string;
    firstName: string;
    lastName: string;
    clubName?: string;
    organisationId?: string;
}

interface MatchFilter {
    tournamentId?: string;
    status?: MatchStatus | "ALL";
}

interface MatchState {
    filters: MatchFilter;
    matches: MatchItem[];
    selectedMatch: MatchItem | null;
    events: MatchEventItem[];
    players: PlayerItem[];
    loadingList: boolean;
    loadingDetail: boolean;
    error?: string | null;
    setFilters: (partial: Partial<MatchFilter>) => void;
    loadMatches: () => Promise<void>;
    loadMatchesByTournament: (tournamentId: string) => Promise<void>;
    loadMatchDetail: (matchId: string) => Promise<void>;
    addEvent: (matchId: string, event: Omit<MatchEventItem, "id">) => Promise<void>;
    removeEvent: (eventId: string, matchId: string) => Promise<void>;
    cancelMatch: (matchId: string) => Promise<void>;
    deleteMatch: (matchId: string) => Promise<void>;
    deleteMatches: (matchIds: string[]) => Promise<void>;
    loadPlayers: () => Promise<void>;
}

export const useMatchesStore = create<MatchState>((set, get) => ({
    filters: { status: "ALL" },
    matches: [],
    selectedMatch: null,
    events: [],
    players: [],
    loadingList: false,
    loadingDetail: false,
    error: null,

    setFilters: (partial) => {
        set((state) => ({ filters: { ...state.filters, ...partial } }));
        get().loadMatches();
    },

    loadMatches: async () => {
        set({ loadingList: true, error: null });
        try {
            const { filters } = get();
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
            const params: any = {};
            if (filters.tournamentId) params.tournamentId = filters.tournamentId;
            if (filters.status && filters.status !== "ALL") params.status = filters.status;

            const response = await fetchMatches(params);
            set({ matches: response.data });
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } catch (error: any) {
            console.error("Failed to load matches", error);
            set({ error: "Failed to load matches" });
        } finally {
            set({ loadingList: false });
        }
    },

    loadMatchesByTournament: async (tournamentId: string) => {
        set({ loadingList: true, error: null });
        try {
            const response = await fetchMatchesByTournament(tournamentId);
            set({ matches: response.data });
        } catch (error: any) {
            console.error("Failed to load matches by tournament", error);
            set({ error: "Failed to load matches" });
        } finally {
            set({ loadingList: false });
        }
    },

    loadMatchDetail: async (matchId: string) => {
        set({ loadingDetail: true, error: null, selectedMatch: null, events: [] });
        try {
            const [matchRes, eventsRes] = await Promise.all([
                fetchMatch(matchId),
                fetchMatchEvents(matchId)
            ]);
            set({ selectedMatch: matchRes.data, events: eventsRes.data });
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } catch (error: any) {
            console.error("Failed to load match detail", error);
            set({ error: "Failed to load match detail" });
        } finally {
            set({ loadingDetail: false });
        }
    },

    loadPlayers: async () => {
        try {
            const response = await fetchPlayers();
            set({ players: response.data });
        } catch (error) {
            console.error("Failed to load players", error);
        }
    },

    addEvent: async (matchId, event) => {
        try {
            await createMatchEvent(matchId, event);
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } catch (error: any) {
            console.error("Failed to add event", error);
            set({ error: "Failed to add event" });
            throw error; // Re-throw to let component handle it
        }
        // The event is saved at this point, so a failed refresh must not report the save as failed.
        try {
            const eventsRes = await fetchMatchEvents(matchId);
            set({ events: eventsRes.data });
        } catch (error) {
            console.error("Event saved, but refreshing the event list failed", error);
        }
    },

    removeEvent: async (eventId, matchId) => {
        try {
            await deleteMatchEvent(eventId);
            // Refresh events
            const eventsRes = await fetchMatchEvents(matchId);
            set({ events: eventsRes.data });
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } catch (error: any) {
            console.error("Failed to remove event", error);
            set({ error: "Failed to remove event" });
            throw error; // Re-throw to let component handle it
        }
    },

    cancelMatch: async (matchId) => {
        try {
            const { selectedMatch } = get();
            if (!selectedMatch) return;

            // Create update payload with CANCELLED status
            const updatePayload = {
                matchDate: selectedMatch.matchDate,
                kickOffTime: selectedMatch.kickOffTime,
                venue: selectedMatch.venue,
                status: MatchStatus.CANCELLED,
                homeScore: selectedMatch.homeScore,
                awayScore: selectedMatch.awayScore,
                phase: selectedMatch.phase,
                matchCode: selectedMatch.matchCode
            };

            await updateMatch(matchId, updatePayload);

            // Update local state
            set({ selectedMatch: { ...selectedMatch, status: MatchStatus.CANCELLED } });

            // Update in list as well
            const { matches } = get();
            const updatedMatches = matches.map(m => m.id === matchId ? { ...m, status: MatchStatus.CANCELLED } : m);
            set({ matches: updatedMatches });

            // eslint-disable-next-line @typescript-eslint/no-explicit-any
        } catch (error: any) {
            console.error("Failed to cancel match", error);
            set({ error: "Failed to cancel match" });
        }
    },

    deleteMatch: async (matchId) => {
        try {
            await deleteMatchApi(matchId);
            // Remove from local state
            const { matches } = get();
            const updatedMatches = matches.filter(m => m.id !== matchId);
            set({ matches: updatedMatches });
        } catch (error: any) {
            console.error("Failed to delete match", error);
            set({ error: "Failed to delete match" });
            throw error;
        }
    },

    deleteMatches: async (matchIds) => {
        try {
            await deleteMatchesApi(matchIds);
            // Remove from local state
            const { matches } = get();
            const updatedMatches = matches.filter(m => !matchIds.includes(m.id));
            set({ matches: updatedMatches });
        } catch (error: any) {
            console.error("Failed to delete matches", error);
            set({ error: "Failed to delete matches" });
            throw error;
        }
    }
}));
