package com.necocasino.text;

import java.text.Normalizer;
import java.util.Locale;

/** What the API asks of the texts people write, and how it compares them. */
public final class Texts {

    /** Something to read, by Unicode's idea of a blank, and no NUL, which Postgres can't store. */
    public static final String READABLE = "(?U)[^\\x00]*[^\\x00\\s][^\\x00]*";

    private Texts() {
    }

    /** The text without case or accents. */
    public static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
