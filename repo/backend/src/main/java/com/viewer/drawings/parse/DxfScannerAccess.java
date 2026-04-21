package com.viewer.drawings.parse;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper that exposes the raw (code, value) pair stream of a DXF document
 * so specialised consumers like {@link DxfToSvgConverter} can walk it
 * without re-implementing the tokeniser. Uses the same parsing logic as
 * {@link DxfScanner} internally.
 */
final class DxfScannerAccess {

    private DxfScannerAccess() {}

    static List<DxfScanner.Pair> pairs(String content) {
        String[] lines = content.split("\\r?\\n", -1);
        List<DxfScanner.Pair> out = new ArrayList<>(Math.max(16, lines.length / 2));
        for (int i = 0; i + 1 < lines.length; i += 2) {
            String codeRaw = lines[i].trim();
            String value = lines[i + 1];
            if (codeRaw.isEmpty()) continue;
            try {
                int code = Integer.parseInt(codeRaw);
                out.add(new DxfScanner.Pair(code, value.strip()));
            } catch (NumberFormatException ex) {
                return out;
            }
        }
        return out;
    }
}
