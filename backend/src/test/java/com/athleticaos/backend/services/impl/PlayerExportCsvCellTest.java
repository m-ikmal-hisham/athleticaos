package com.athleticaos.backend.services.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerExportCsvCellTest {

    @Test
    void plainValueIsUnchanged() {
        assertEquals("Aiman", PlayerServiceImpl.csvCell("Aiman"));
    }

    @Test
    void nullOrEmptyIsBlank() {
        assertEquals("", PlayerServiceImpl.csvCell(null));
        assertEquals("", PlayerServiceImpl.csvCell(""));
    }

    @Test
    void commaAndQuoteAreQuoted() {
        assertEquals("\"Team A; Team, B\"", PlayerServiceImpl.csvCell("Team A; Team, B"));
        assertEquals("\"Ah \"\"Boy\"\" Lim\"", PlayerServiceImpl.csvCell("Ah \"Boy\" Lim"));
    }

    @Test
    void formulaLikeValuesAreNeutralised() {
        assertEquals("\"'=HYPERLINK(1)\"", PlayerServiceImpl.csvCell("=HYPERLINK(1)"));
        assertEquals("\"'+60123\"", PlayerServiceImpl.csvCell("+60123"));
        assertEquals("\"'@x\"", PlayerServiceImpl.csvCell("@x"));
    }
}
