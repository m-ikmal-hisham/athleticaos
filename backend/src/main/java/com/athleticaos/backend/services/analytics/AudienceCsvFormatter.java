package com.athleticaos.backend.services.analytics;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.CsvExportRow;

import java.util.List;

/**
 * Formats Audience CSV exports with RFC 4180 quoting and spreadsheet formula-injection neutralisation.
 */
public final class AudienceCsvFormatter {

    static final String HEADER = "day,page_type,device,lang,views,visitors\n";

    private AudienceCsvFormatter() {
    }

    public static String format(List<CsvExportRow> rows) {
        StringBuilder sb = new StringBuilder(HEADER.length() + rows.size() * 48);
        sb.append(HEADER);
        for (CsvExportRow row : rows) {
            sb.append(escapeCell(row.day() != null ? row.day().toString() : ""))
                    .append(',')
                    .append(escapeCell(row.pageType()))
                    .append(',')
                    .append(escapeCell(row.device()))
                    .append(',')
                    .append(escapeCell(row.lang()))
                    .append(',')
                    .append(row.views())
                    .append(',')
                    .append(row.visitors())
                    .append('\n');
        }
        return sb.toString();
    }

    /**
     * Neutralises leading formula characters (=, +, -, @, tab, carriage return) and quotes RFC 4180 special chars.
     */
    public static String escapeCell(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String safe = raw;
        char first = safe.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            safe = "'" + safe;
        }
        boolean needsQuoting = false;
        for (int i = 0; i < safe.length(); i++) {
            char c = safe.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                needsQuoting = true;
                break;
            }
        }
        if (!needsQuoting) {
            return safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
