package main.java.net.osmand.osmandapidemo;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Presentation only. Never mutates MassGIS source fields or known-good addresses. */
public final class MassGisDisplayName {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern KEEP = Pattern.compile("(?:US|USA|MA|PO|N|S|E|W|NE|NW|SE|SW|II|III|IV|VI|VII|VIII|IX|XI|XII|[0-9]+[A-Z])");
    private MassGisDisplayName() {}
    public static String format(String value) {
        if (value == null || !value.equals(value.toUpperCase(Locale.US))) return value;
        Matcher m = WORD.matcher(value);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String token = m.group();
            String formatted = token;
            if (!KEEP.matcher(token).matches()) {
                String lower = token.toLowerCase(Locale.US);
                formatted = Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(formatted));
        }
        m.appendTail(out);
        return out.toString();
    }
    private static void expect(String raw, String expected) {
        String actual = format(raw);
        if (!expected.equals(actual)) throw new AssertionError(raw + " -> " + actual + ", expected " + expected);
    }
    public static void main(String[] args) {
        expect("WEST MYRTLE STREET", "West Myrtle Street");
        expect("ORANGE", "Orange");
        expect("NEW SALEM", "New Salem");
        expect("O'BRIEN ROAD", "O'Brien Road");
        expect("NORTH-SOUTH ROAD", "North-South Road");
        expect("US ROUTE 202", "US Route 202");
        expect("2ND STREET NW", "2nd Street NW");
        expect("35A", "35A");
        expect("McDonald Road", "McDonald Road");
        expect("KING GEORGE III ROAD", "King George III Road");
        System.out.println("MassGIS display naming tests passed");
    }
}
