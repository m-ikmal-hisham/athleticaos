export interface LineupPlayerLinkInput {
    playerId?: string | null;
    playerSlug?: string | null;
    playerRemoved?: boolean;
}

export function getTeamProfileHref(teamId?: string | null): string | null {
    const id = teamId?.trim();
    if (!id) {
        return null;
    }
    return `/teams/${encodeURIComponent(id)}`;
}

export function getPlayerProfileHref(player?: LineupPlayerLinkInput | null): string | null {
    if (!player || player.playerRemoved) {
        return null;
    }
    const id = player.playerId?.trim();
    if (!id) {
        return null;
    }
    const slug = player.playerSlug?.trim();
    return `/players/${encodeURIComponent(slug || id)}`;
}
