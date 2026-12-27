package com.athleticaos.backend.services.fixture;

import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.TournamentVenue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FixtureReferenceCalculatorTest {

    private static TournamentVenue venue(String name, String shortName, int displayOrder) {
        return TournamentVenue.builder()
                .id(UUID.randomUUID())
                .name(name)
                .shortName(shortName)
                .displayOrder(displayOrder)
                .deleted(false)
                .build();
    }

    private static Match match(LocalDate date, LocalTime time, TournamentVenue tv, String venueStr, Integer number) {
        return Match.builder()
                .id(UUID.randomUUID())
                .matchDate(date)
                .kickOffTime(time)
                .tournamentVenue(tv)
                .venue(venueStr)
                .matchNumber(number)
                .deleted(false)
                .build();
    }

    @Test
    @DisplayName("Start-date day numbering accounts for calendar offset including rest days")
    void startDateDayNumbering() {
        LocalDate start = LocalDate.of(2026, 5, 1);
        TournamentVenue vA = venue("Field 1", "A", 0);

        Match day1 = match(LocalDate.of(2026, 5, 1), LocalTime.of(9, 0), vA, "Field 1", 1);
        Match day3 = match(LocalDate.of(2026, 5, 3), LocalTime.of(10, 0), vA, "Field 1", 2);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(start, List.of(day1, day3), List.of(vA));

        assertThat(refs).containsEntry(day1.getId(), "D1-A01");
        assertThat(refs).containsEntry(day3.getId(), "D3-A01");
    }

    @Test
    @DisplayName("Fallback rank numbering when startDate is null or any match predates startDate")
    void fallbackRankNumbering() {
        TournamentVenue vA = venue("Field 1", "A", 0);

        Match m1 = match(LocalDate.of(2026, 5, 1), LocalTime.of(9, 0), vA, "Field 1", 1);
        Match m2 = match(LocalDate.of(2026, 5, 4), LocalTime.of(9, 0), vA, "Field 1", 2);

        // Null start date -> rank 1, 2
        Map<UUID, String> nullStartRefs = FixtureReferenceCalculator.calculate(null, List.of(m2, m1), List.of(vA));
        assertThat(nullStartRefs).containsEntry(m1.getId(), "D1-A01");
        assertThat(nullStartRefs).containsEntry(m2.getId(), "D2-A01");

        // Any match before tournament start date -> whole tournament falls back to distinct-date rank
        LocalDate laterStart = LocalDate.of(2026, 5, 4);
        Map<UUID, String> preStartRefs = FixtureReferenceCalculator.calculate(laterStart, List.of(m1, m2), List.of(vA));
        assertThat(preStartRefs).containsEntry(m1.getId(), "D1-A01");
        assertThat(preStartRefs).containsEntry(m2.getId(), "D2-A01");
    }

    @Test
    @DisplayName("Single-letter shortName uses no hyphen; lowercase input is uppercased")
    void singleLetterShortName() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue v1 = venue("Pitch C", " c ", 0);

        Match m1 = match(d, LocalTime.of(9, 0), v1, null, 1);
        Match m2 = match(d, LocalTime.of(9, 30), v1, null, 2);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(d, List.of(m1, m2), List.of(v1));

        assertThat(refs).containsEntry(m1.getId(), "D1-C01");
        assertThat(refs).containsEntry(m2.getId(), "D1-C02");
    }

    @Test
    @DisplayName("2-3 char codes and single-digit codes include hyphen; letters, digits, mixed, lowercase supported")
    void multiCharAndDigitCodesUseHyphen() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue vEva = venue("Eva Field", "eva", 0);
        TournamentVenue vP1 = venue("Pitch 1", "p1", 1);
        TournamentVenue vF10 = venue("Field 10", "F10", 2);
        TournamentVenue vNum = venue("Numbered", "12", 3);
        TournamentVenue vSingleDigit = venue("Single Digit", "1", 4);

        Match mEva = match(d, LocalTime.of(9, 0), vEva, null, 1);
        Match mP1 = match(d, LocalTime.of(9, 0), vP1, null, 2);
        Match mF10 = match(d, LocalTime.of(9, 0), vF10, null, 3);
        Match mNum = match(d, LocalTime.of(9, 0), vNum, null, 4);
        Match mSingleDigit = match(d, LocalTime.of(9, 0), vSingleDigit, null, 5);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(mEva, mP1, mF10, mNum, mSingleDigit),
                List.of(vEva, vP1, vF10, vNum, vSingleDigit)
        );

        assertThat(refs).containsEntry(mEva.getId(), "D1-EVA-01");
        assertThat(refs).containsEntry(mP1.getId(), "D1-P1-01");
        assertThat(refs).containsEntry(mF10.getId(), "D1-F10-01");
        assertThat(refs).containsEntry(mNum.getId(), "D1-12-01");
        assertThat(refs).containsEntry(mSingleDigit.getId(), "D1-1-01");
    }

    @Test
    @DisplayName("Invalid shortName (4+ chars, spaces, symbols) falls back to positional letter")
    void invalidShortNameFallsBackToPositionalLetter() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue vLong = venue("Main", "MAIN", 0);
        TournamentVenue vSpace = venue("North", "N 1", 1);
        TournamentVenue vHyphen = venue("South", "S-1", 2);
        TournamentVenue vSymbol = venue("East", "E#1", 3);

        Match m0 = match(d, LocalTime.of(9, 0), vLong, null, 1);
        Match m1 = match(d, LocalTime.of(9, 0), vSpace, null, 2);
        Match m2 = match(d, LocalTime.of(9, 0), vHyphen, null, 3);
        Match m3 = match(d, LocalTime.of(9, 0), vSymbol, null, 4);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(m0, m1, m2, m3),
                List.of(vLong, vSpace, vHyphen, vSymbol)
        );

        assertThat(refs).containsEntry(m0.getId(), "D1-A01");
        assertThat(refs).containsEntry(m1.getId(), "D1-B01");
        assertThat(refs).containsEntry(m2.getId(), "D1-C01");
        assertThat(refs).containsEntry(m3.getId(), "D1-D01");
    }

    @Test
    @DisplayName("Duplicate codes are resolved uniquely by displayOrder, skipping taken letters")
    void duplicateCodesMadeUnique() {
        LocalDate d = LocalDate.of(2026, 5, 1);

        // Case 1: two venues both shortName "A"
        TournamentVenue a1 = venue("First", "A", 0);
        TournamentVenue a2 = venue("Second", "A", 1);
        Match mA1 = match(d, LocalTime.of(9, 0), a1, null, 1);
        Match mA2 = match(d, LocalTime.of(9, 0), a2, null, 2);

        Map<UUID, String> refs1 = FixtureReferenceCalculator.calculate(d, List.of(mA1, mA2), List.of(a1, a2));
        assertThat(refs1).containsEntry(mA1.getId(), "D1-A01");
        assertThat(refs1).containsEntry(mA2.getId(), "D1-B01");

        // Case 2: first venue shortName "B", second venue empty (would generate "B", skips to "C")
        TournamentVenue b1 = venue("First", "B", 0);
        TournamentVenue b2 = venue("Second", null, 1);
        Match mB1 = match(d, LocalTime.of(9, 0), b1, null, 1);
        Match mB2 = match(d, LocalTime.of(9, 0), b2, null, 2);

        Map<UUID, String> refs2 = FixtureReferenceCalculator.calculate(d, List.of(mB1, mB2), List.of(b1, b2));
        assertThat(refs2).containsEntry(mB1.getId(), "D1-B01");
        assertThat(refs2).containsEntry(mB2.getId(), "D1-C01");
    }

    @Test
    @DisplayName("Unlinked string venue matches tournament venue case-insensitively by trimmed name; unmatched returns null")
    void unlinkedStringVenueMatching() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue v1 = venue("Padang A", "PA", 0);

        Match linked = match(d, LocalTime.of(9, 0), v1, "Padang A", 1);
        Match unlinkedMatched = match(d, LocalTime.of(9, 30), null, "  padang a  ", 2);
        Match unlinkedUnknown = match(d, LocalTime.of(10, 0), null, "Unknown Field", 3);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(linked, unlinkedMatched, unlinkedUnknown),
                List.of(v1)
        );

        assertThat(refs).containsEntry(linked.getId(), "D1-PA-01");
        assertThat(refs).containsEntry(unlinkedMatched.getId(), "D1-PA-02");
        assertThat(refs).doesNotContainKey(unlinkedUnknown.getId());
    }

    @Test
    @DisplayName("Missing date, kick-off time, blank venue, or deleted match produces no ref")
    void missingDataProducesNull() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue v1 = venue("Pitch A", "A", 0);

        Match noDate = match(null, LocalTime.of(9, 0), v1, "Pitch A", 1);
        Match noTime = match(d, null, v1, "Pitch A", 2);
        Match blankVenue = match(d, LocalTime.of(9, 0), null, "   ", 3);
        Match nullVenue = match(d, LocalTime.of(9, 0), null, null, 4);
        Match deleted = match(d, LocalTime.of(9, 0), v1, "Pitch A", 5);
        deleted.setDeleted(true);
        Match valid = match(d, LocalTime.of(10, 0), v1, "Pitch A", 6);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(noDate, noTime, blankVenue, nullVenue, deleted, valid),
                List.of(v1)
        );

        assertThat(refs).hasSize(1);
        assertThat(refs).containsEntry(valid.getId(), "D1-A01");
    }

    @Test
    @DisplayName("Tie-break on identical kick-off time uses matchNumber then match id")
    void tieBreakByMatchNumberThenId() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue v1 = venue("Pitch A", "A", 0);

        Match mNum5 = match(d, LocalTime.of(9, 0), v1, null, 5);
        Match mNum2 = match(d, LocalTime.of(9, 0), v1, null, 2);

        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Match mSameNumHigh = Match.builder()
                .id(highId).matchDate(d).kickOffTime(LocalTime.of(9, 0))
                .tournamentVenue(v1).matchNumber(10).deleted(false).build();
        Match mSameNumLow = Match.builder()
                .id(lowId).matchDate(d).kickOffTime(LocalTime.of(9, 0))
                .tournamentVenue(v1).matchNumber(10).deleted(false).build();

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(mNum5, mSameNumHigh, mNum2, mSameNumLow),
                List.of(v1)
        );

        assertThat(refs).containsEntry(mNum2.getId(), "D1-A01");
        assertThat(refs).containsEntry(mNum5.getId(), "D1-A02");
        assertThat(refs).containsEntry(mSameNumLow.getId(), "D1-A03");
        assertThat(refs).containsEntry(mSameNumHigh.getId(), "D1-A04");
    }

    @Test
    @DisplayName("More than 26 venues roll over to AA, AB (with hyphen since 2 chars)")
    void moreThan26Venues() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        List<TournamentVenue> venues = new ArrayList<>();
        List<Match> matches = new ArrayList<>();

        for (int i = 0; i < 28; i++) {
            TournamentVenue v = venue(String.format("Venue %02d", i), null, i);
            venues.add(v);
            matches.add(match(d, LocalTime.of(9, 0), v, null, i + 1));
        }

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(d, matches, venues);

        assertThat(refs).containsEntry(matches.get(0).getId(), "D1-A01");
        assertThat(refs).containsEntry(matches.get(25).getId(), "D1-Z01");
        assertThat(refs).containsEntry(matches.get(26).getId(), "D1-AA-01");
        assertThat(refs).containsEntry(matches.get(27).getId(), "D1-AB-01");
    }

    @Test
    @DisplayName("More than 99 matches on a single field/day format 01..99 then 100+")
    void moreThan99Matches() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue v1 = venue("Pitch A", "A", 0);
        List<Match> matches = new ArrayList<>();

        for (int i = 0; i < 101; i++) {
            matches.add(match(d, LocalTime.of(8, 0).plusMinutes(i * 5L), v1, null, i + 1));
        }

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(d, matches, List.of(v1));

        assertThat(refs).containsEntry(matches.get(0).getId(), "D1-A01");
        assertThat(refs).containsEntry(matches.get(98).getId(), "D1-A99");
        assertThat(refs).containsEntry(matches.get(99).getId(), "D1-A100");
        assertThat(refs).containsEntry(matches.get(100).getId(), "D1-A101");
    }

    @Test
    @DisplayName("Blank venue first and organiser code 'A' second assigns B and A")
    void blankFirstAndOrganiserASecondGivesBAndA() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue vBlank = venue("Field 1", "", 0);
        TournamentVenue vA = venue("Field 2", "A", 1);

        Match mBlank = match(d, LocalTime.of(9, 0), vBlank, null, 1);
        Match mA = match(d, LocalTime.of(9, 0), vA, null, 2);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(mBlank, mA),
                List.of(vBlank, vA)
        );

        assertThat(refs).containsEntry(mBlank.getId(), "D1-B01");
        assertThat(refs).containsEntry(mA.getId(), "D1-A01");
    }

    @Test
    @DisplayName("Two venues with the same name, blank first and 'A' second: unlinked match uses first venue's code")
    void sameVenueNameBlankFirstAndASecondUnlinkedUsesFirstVenueCode() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue vBlank = venue("Main Pitch", "", 0);
        TournamentVenue vA = venue("Main Pitch", "A", 1);

        Match mBlank = match(d, LocalTime.of(9, 0), vBlank, "Main Pitch", 1);
        Match mA = match(d, LocalTime.of(9, 0), vA, "Main Pitch", 2);
        Match mUnlinked = match(d, LocalTime.of(9, 30), null, "Main Pitch", 3);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(mBlank, mA, mUnlinked),
                List.of(vBlank, vA)
        );

        assertThat(refs).containsEntry(mBlank.getId(), "D1-B01");
        assertThat(refs).containsEntry(mA.getId(), "D1-A01");
        assertThat(refs).containsEntry(mUnlinked.getId(), "D1-B02");
    }

    @Test
    @DisplayName("Two venues both 'A' get different codes and the first in VENUE_ORDER keeps A")
    void twoVenuesBothAGetDifferentCodesAndFirstKeepsA() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        TournamentVenue vFirst = venue("Pitch 1", "A", 0);
        TournamentVenue vSecond = venue("Pitch 2", "A", 1);

        Match m1 = match(d, LocalTime.of(9, 0), vFirst, null, 1);
        Match m2 = match(d, LocalTime.of(9, 0), vSecond, null, 2);

        Map<UUID, String> refs = FixtureReferenceCalculator.calculate(
                d,
                List.of(m1, m2),
                List.of(vFirst, vSecond)
        );

        assertThat(refs).containsEntry(m1.getId(), "D1-A01");
        assertThat(refs).containsEntry(m2.getId(), "D1-B01");
        assertThat(refs.get(m1.getId())).isNotEqualTo(refs.get(m2.getId()));
    }

    @Test
    @DisplayName("Input venue list order does not matter, including tie-break on venue ID")
    void inputVenueOrderDoesNotMatterIncludingVenueIdTieBreak() {
        LocalDate d = LocalDate.of(2026, 5, 1);
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("00000000-0000-0000-0000-000000000002");

        TournamentVenue vLow = TournamentVenue.builder()
                .id(lowId).name("Shared Pitch").shortName("").displayOrder(0).deleted(false).build();
        TournamentVenue vHigh = TournamentVenue.builder()
                .id(highId).name("Shared Pitch").shortName("A").displayOrder(0).deleted(false).build();
        TournamentVenue vThird = venue("Other Pitch", "A", 1);

        Match mLow = match(d, LocalTime.of(9, 0), vLow, "Shared Pitch", 1);
        Match mHigh = match(d, LocalTime.of(9, 0), vHigh, "Shared Pitch", 2);
        Match mThird = match(d, LocalTime.of(9, 0), vThird, "Other Pitch", 3);
        Match mUnlinked = match(d, LocalTime.of(9, 30), null, "Shared Pitch", 4);

        List<Match> matches = List.of(mLow, mHigh, mThird, mUnlinked);

        Map<UUID, String> refsOrder1 = FixtureReferenceCalculator.calculate(d, matches, List.of(vLow, vHigh, vThird));
        Map<UUID, String> refsOrder2 = FixtureReferenceCalculator.calculate(d, matches, List.of(vThird, vHigh, vLow));
        Map<UUID, String> refsOrder3 = FixtureReferenceCalculator.calculate(d, matches, List.of(vHigh, vThird, vLow));

        assertThat(refsOrder1)
                .containsEntry(mLow.getId(), "D1-B01")
                .containsEntry(mHigh.getId(), "D1-A01")
                .containsEntry(mThird.getId(), "D1-C01")
                .containsEntry(mUnlinked.getId(), "D1-B02");
        assertThat(refsOrder2).isEqualTo(refsOrder1);
        assertThat(refsOrder3).isEqualTo(refsOrder1);
    }

    @Test
    @DisplayName("Lower-case organiser codes are reserved before fallbacks and deduplicated case-insensitively")
    void lowercaseOrganiserCodesArePreservedAndDeduplicated() {
        LocalDate d = LocalDate.of(2026, 5, 1);

        // Blank first, lower-case "a" second -> B and A
        TournamentVenue vBlank = venue("Field 1", null, 0);
        TournamentVenue vLowerA = venue("Field 2", "a", 1);
        Match mBlank = match(d, LocalTime.of(9, 0), vBlank, null, 1);
        Match mLowerA = match(d, LocalTime.of(9, 0), vLowerA, null, 2);

        Map<UUID, String> refs1 = FixtureReferenceCalculator.calculate(
                d,
                List.of(mBlank, mLowerA),
                List.of(vBlank, vLowerA)
        );

        assertThat(refs1).containsEntry(mBlank.getId(), "D1-B01");
        assertThat(refs1).containsEntry(mLowerA.getId(), "D1-A01");

        // Duplicate case-insensitive codes: "a" first, "A" second -> A and B
        TournamentVenue vFirstLower = venue("Field 3", "a", 0);
        TournamentVenue vSecondUpper = venue("Field 4", "A", 1);
        Match mFirstLower = match(d, LocalTime.of(9, 0), vFirstLower, null, 1);
        Match mSecondUpper = match(d, LocalTime.of(9, 0), vSecondUpper, null, 2);

        Map<UUID, String> refs2 = FixtureReferenceCalculator.calculate(
                d,
                List.of(mFirstLower, mSecondUpper),
                List.of(vFirstLower, vSecondUpper)
        );

        assertThat(refs2).containsEntry(mFirstLower.getId(), "D1-A01");
        assertThat(refs2).containsEntry(mSecondUpper.getId(), "D1-B01");
    }
}
