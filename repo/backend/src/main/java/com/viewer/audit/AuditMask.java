package com.viewer.audit;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * plan.md §8 CSV export: "Mask password_hash and session tokens to
 * ***MASKED***." Values are masked regardless of where they appear (before,
 * after, or in the source_ip column used for pattern matches).
 */
public final class AuditMask {

    public static final String MASK = "***MASKED***";

    private static final Pattern[] PATTERNS = new Pattern[]{
        Pattern.compile("(\"password_hash\"\\s*:\\s*)\"[^\"]*\""),
        Pattern.compile("(\"passwordHash\"\\s*:\\s*)\"[^\"]*\""),
        Pattern.compile("(\"password\"\\s*:\\s*)\"[^\"]*\""),
        Pattern.compile("(\"token\"\\s*:\\s*)\"[^\"]*\""),
        Pattern.compile("(\"token_hash\"\\s*:\\s*)\"[^\"]*\""),
        Pattern.compile("(\"sessionToken\"\\s*:\\s*)\"[^\"]*\"")
    };

    private AuditMask() {}

    public static String mask(String input) {
        if (input == null) return null;
        String out = input;
        for (Pattern p : PATTERNS) {
            Matcher m = p.matcher(out);
            out = m.replaceAll("$1\"" + MASK + "\"");
        }
        return out;
    }
}
