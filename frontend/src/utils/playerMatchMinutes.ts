import type { PlayerMatchHistoryItem } from '@/api/public.api';

/**
 * Minutes count only for played COMPLETED matches (not WALKOVER or BYE).
 */
export function hasCountedMinutes(
    item: Pick<PlayerMatchHistoryItem, 'status' | 'resultType'>
): boolean {
    return item.status === 'COMPLETED'
        && item.resultType !== 'WALKOVER'
        && item.resultType !== 'BYE';
}
