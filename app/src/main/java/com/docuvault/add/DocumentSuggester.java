package com.docuvault.add;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guesses a name, category and expiry date from a document's recognised text. The user
 * always checks the guess before saving. Plain Java, with no Android dependencies.
 */
public final class DocumentSuggester {
    public static final class Suggestion {
        /** Empty when nothing could be worked out. expiryIso is yyyy-MM-dd. */
        public final String title, category, expiryIso;
        Suggestion(String title, String category, String expiryIso) {
            this.title = title; this.category = category; this.expiryIso = expiryIso;
        }
    }

    // {words to look for, suggested name, suggested category}; the first match wins.
    private static final String[][] TYPES = {
            {"motor insurance|vehicle insurance|two wheeler.*policy|private car.*policy", "Vehicle insurance", "Vehicle"},
            {"driving licen[cs]e|driver'?s? licen[cs]e", "Driving licence", "Vehicle"},
            {"registration certificate|certificate of registration", "Vehicle registration", "Vehicle"},
            {"pollution under control", "Pollution certificate", "Vehicle"},
            {"\\bpassport\\b", "Passport", "Personal"},
            {"aadhaa?r|unique identification authority", "Aadhaar card", "Personal"},
            {"permanent account number|income tax department", "PAN card", "Personal"},
            {"health insurance|mediclaim", "Health insurance", "Personal"},
            {"insurance", "Insurance policy", "Personal"},
            {"mark ?sheet|statement of marks|report card", "Mark sheet", "Education"},
            {"rent(al)? agreement|lease agreement", "Rental agreement", "Personal"},
            {"warranty", "Warranty card", "Personal"},
            {"\\binvoice\\b|\\breceipt\\b", "Invoice", "Personal"},
    };

    private static final String DATE =
            "(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{4}|\\d{1,2}[ \\-][A-Za-z]{3,9}[ \\-,]+\\d{4})";
    private static final Pattern EXPIRY_LABEL = Pattern.compile(
            "expiry|expires|expiration|valid ?(till|until|upto|up to|thru)|validity|date of expiry|\\bto midnight\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_PATTERN = Pattern.compile(DATE);

    private DocumentSuggester() { }

    public static Suggestion suggest(String text) {
        String source = text == null ? "" : text;
        String lower = source.toLowerCase(Locale.ROOT);
        String title = "", category = "";
        for (String[] type : TYPES) {
            if (Pattern.compile(type[0]).matcher(lower).find()) { title = type[1]; category = type[2]; break; }
        }
        return new Suggestion(title, category, expiryIn(source));
    }

    /** Only a date printed just after an expiry label counts; other dates are ignored. */
    private static String expiryIn(String text) {
        Matcher label = EXPIRY_LABEL.matcher(text);
        String best = "";
        while (label.find()) {
            Matcher date = DATE_PATTERN.matcher(text.substring(label.end(), Math.min(text.length(), label.end() + 60)));
            while (date.find()) {
                String iso = toIso(date.group(1));
                // "Valid from A until B": keep the latest.
                if (iso.compareTo(best) > 0) best = iso;
            }
        }
        return best;
    }

    private static String toIso(String value) {
        String normal = value.matches("\\d{4}-.*") ? value : value.replaceAll("[.\\-/, ]+", "/");
        String[] patterns = value.matches("\\d{4}-.*") ? new String[]{"yyyy-MM-dd"}
                : new String[]{"dd/MM/yyyy", "dd/MMM/yyyy"};
        for (String pattern : patterns) {
            if (pattern.equals("dd/MM/yyyy") && !normal.matches("\\d+/\\d+/\\d+")) continue;
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
            format.setLenient(false);
            try {
                Date parsed = format.parse(normal);
                if (parsed != null) {
                    String iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed);
                    if (iso.compareTo("1990") > 0 && iso.compareTo("2100") < 0) return iso;
                }
            } catch (ParseException ignored) { }
        }
        return "";
    }
}
