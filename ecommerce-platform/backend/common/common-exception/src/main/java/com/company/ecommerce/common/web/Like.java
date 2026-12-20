package com.company.ecommerce.common.web;

/** Helper for SQL LIKE patterns built from user input. Use together with escape character '\\'. */
public final class Like {

    public static final char ESCAPE = '\\';

    private Like() {
    }

    /** Escapes %, _ and the escape character, then wraps as a contains pattern, lower-cased. */
    public static String contains(String input) {
        String escaped = input.trim().toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
