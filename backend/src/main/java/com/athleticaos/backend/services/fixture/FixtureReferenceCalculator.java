package com.athleticaos.backend.services.fixture;

import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.TournamentVenue;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Pure, stateless calculator for human-readable fixture references (e.g. "D1-A01", "D2-EVA-05").
 * Computed on read from all non-deleted matches of a single tournament and its venues; never stored.
 */
public final class FixtureReferenceCalculator {

    public static final String INVALID_VENUE_CODE_MESSAGE = "Venue code must be 1 to 3 letters or numbers.";

    private static final Pattern VALID_FIELD_CODE = Pattern.compile("^[A-Za-z0-9]{1,3}$");

    private static final Comparator<TournamentVenue> VENUE_ORDER = Comparator
            .comparingInt((TournamentVenue v) -> v.getDisplayOrder() != null ? v.getDisplayOrder() : 0)
            .thenComparing(v -> v.getName() != null ? v.getName() : "", Comparator.naturalOrder())
            .thenComparing(TournamentVenue::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private static final Comparator<FixtureMatchRow> SLOT_ORDER = Comparator
            .comparing(FixtureMatchRow::kickOffTime)
            .thenComparing(FixtureMatchRow::matchNumber, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(r -> r.matchId().toString());

    private FixtureReferenceCalculator() {
    }

    /**
     * Checks whether a raw shortName/code is a valid 1-3 character alphanumeric field code (A-Z, 0-9).
     */
    public static boolean isValidFieldCode(String raw) {
        if (raw == null) {
            return false;
        }
        return VALID_FIELD_CODE.matcher(raw.trim()).matches();
    }

    /**
     * Trims and uppercases a raw shortName if it is a valid 1-3 character A-Z/0-9 code; otherwise returns null.
     */
    public static String normalizeValidFieldCode(String raw) {
        if (!isValidFieldCode(raw)) {
            return null;
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Computes fixture references from full Match entities of a single tournament.
     */
    public static Map<UUID, String> calculate(
            LocalDate tournamentStartDate,
            List<Match> matches,
            List<TournamentVenue> venues
    ) {
        if (matches == null || matches.isEmpty()) {
            return Collections.emptyMap();
        }
        List<FixtureMatchRow> rows = new ArrayList<>(matches.size());
        for (Match m : matches) {
            if (m == null || m.getId() == null || m.isDeleted()) {
                continue;
            }
            rows.add(new FixtureMatchRow(
                    m.getId(),
                    null,
                    tournamentStartDate,
                    m.getMatchDate(),
                    m.getKickOffTime(),
                    m.getVenueId(),
                    m.getVenue(),
                    m.getMatchNumber()
            ));
        }
        return calculateFromRows(tournamentStartDate, rows, venues);
    }

    /**
     * Computes fixture references from lightweight FixtureMatchRow projections of a single tournament.
     */
    public static Map<UUID, String> calculateFromRows(
            LocalDate tournamentStartDate,
            List<FixtureMatchRow> rows,
            List<TournamentVenue> venues
    ) {
        if (rows == null || rows.isEmpty() || venues == null || venues.isEmpty()) {
            return Collections.emptyMap();
        }

        // 1. Order non-deleted venues and assign each a unique field code.
        List<TournamentVenue> sortedVenues = new ArrayList<>();
        for (TournamentVenue v : venues) {
            if (v != null && v.getId() != null && !Boolean.TRUE.equals(v.getDeleted())) {
                sortedVenues.add(v);
            }
        }
        if (sortedVenues.isEmpty()) {
            return Collections.emptyMap();
        }
        sortedVenues.sort(VENUE_ORDER);

        Map<UUID, String> codeByVenueId = new HashMap<>(sortedVenues.size());
        Map<String, String> codeByLowerVenueName = new HashMap<>(sortedVenues.size());
        Set<String> usedCodes = new HashSet<>(sortedVenues.size());

        // Pass 1: assign valid organiser codes first (first in VENUE_ORDER keeps duplicates).
        for (TournamentVenue v : sortedVenues) {
            String candidate = normalizeValidFieldCode(v.getShortName());
            if (candidate != null && !usedCodes.contains(candidate)) {
                usedCodes.add(candidate);
                codeByVenueId.put(v.getId(), candidate);
            }
        }

        // Pass 2: assign fallback letters to remaining venues in VENUE_ORDER from their position.
        for (int i = 0; i < sortedVenues.size(); i++) {
            TournamentVenue v = sortedVenues.get(i);
            if (codeByVenueId.containsKey(v.getId())) {
                continue;
            }
            int idx = i;
            String candidate;
            do {
                candidate = indexToLetters(idx++);
            } while (usedCodes.contains(candidate));
            usedCodes.add(candidate);
            codeByVenueId.put(v.getId(), candidate);
        }

        // Populate name fallback map in VENUE_ORDER so shared names still resolve to the first venue.
        for (TournamentVenue v : sortedVenues) {
            if (v.getName() != null && !v.getName().trim().isEmpty()) {
                codeByLowerVenueName.putIfAbsent(
                        v.getName().trim().toLowerCase(Locale.ROOT),
                        codeByVenueId.get(v.getId())
                );
            }
        }

        // 2. Collect distinct match dates and decide start-date vs rank day numbering.
        TreeSet<LocalDate> distinctDates = new TreeSet<>();
        boolean anyBeforeStartDate = false;
        for (FixtureMatchRow row : rows) {
            if (row == null || row.matchId() == null) {
                continue;
            }
            LocalDate date = row.matchDate();
            if (date != null) {
                distinctDates.add(date);
                if (tournamentStartDate != null && date.isBefore(tournamentStartDate)) {
                    anyBeforeStartDate = true;
                }
            }
        }
        if (distinctDates.isEmpty()) {
            return Collections.emptyMap();
        }

        boolean useStartDate = tournamentStartDate != null && !anyBeforeStartDate;
        Map<LocalDate, Long> dayByDate = new HashMap<>(distinctDates.size());
        long rank = 1;
        for (LocalDate date : distinctDates) {
            long dayNumber = useStartDate
                    ? ChronoUnit.DAYS.between(tournamentStartDate, date) + 1
                    : rank;
            dayByDate.put(date, dayNumber);
            rank++;
        }

        // 3. Group eligible matches (have date, kick-off time, and resolved venue) by (matchDate, fieldCode).
        record DayFieldKey(LocalDate date, String fieldCode) {}
        Map<DayFieldKey, List<FixtureMatchRow>> grouped = new HashMap<>();
        for (FixtureMatchRow row : rows) {
            if (row == null || row.matchId() == null || row.matchDate() == null || row.kickOffTime() == null) {
                continue;
            }
            String fieldCode = resolveFieldCode(row, codeByVenueId, codeByLowerVenueName);
            if (fieldCode == null) {
                continue;
            }
            grouped.computeIfAbsent(new DayFieldKey(row.matchDate(), fieldCode), k -> new ArrayList<>()).add(row);
        }

        if (grouped.isEmpty()) {
            return Collections.emptyMap();
        }

        // 4. Sort each (day, field) bucket and format refs.
        Map<UUID, String> result = new HashMap<>();
        for (Map.Entry<DayFieldKey, List<FixtureMatchRow>> entry : grouped.entrySet()) {
            DayFieldKey key = entry.getKey();
            long day = Objects.requireNonNull(dayByDate.get(key.date()));
            String fieldCode = key.fieldCode();
            boolean singleLetter = isSingleLetter(fieldCode);

            List<FixtureMatchRow> bucket = entry.getValue();
            bucket.sort(SLOT_ORDER);

            for (int i = 0; i < bucket.size(); i++) {
                int seq = i + 1;
                String numStr = String.format("%02d", seq);
                String ref = singleLetter
                        ? "D" + day + "-" + fieldCode + numStr
                        : "D" + day + "-" + fieldCode + "-" + numStr;
                result.put(bucket.get(i).matchId(), ref);
            }
        }
        return result;
    }

    private static String resolveFieldCode(
            FixtureMatchRow row,
            Map<UUID, String> codeByVenueId,
            Map<String, String> codeByLowerVenueName
    ) {
        if (row.venueId() != null) {
            return codeByVenueId.get(row.venueId());
        }
        if (row.venue() != null && !row.venue().trim().isEmpty()) {
            return codeByLowerVenueName.get(row.venue().trim().toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private static boolean isSingleLetter(String code) {
        if (code == null || code.length() != 1) {
            return false;
        }
        char c = code.charAt(0);
        return c >= 'A' && c <= 'Z';
    }

    /**
     * Converts a 0-based index into spreadsheet-style uppercase letters: 0->A, ..., 25->Z, 26->AA, 27->AB.
     */
    static String indexToLetters(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.append((char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return sb.reverse().toString();
    }
}
