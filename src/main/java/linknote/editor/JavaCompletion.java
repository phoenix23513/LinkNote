package linknote.editor;

import java.util.*;
import java.util.regex.*;

/** Local suggestions limited to the active Java fenced block. No network and no compiler framework. */
public final class JavaCompletion {
    public record Candidate(String label, String insertion) { }
    public record Offer(int start, int end, String body, List<Candidate> candidates) { }
    private static final List<String> KEYWORDS = List.of("abstract", "boolean", "break", "case", "catch", "class", "continue", "double", "else", "extends", "false", "final", "for", "if", "implements", "import", "instanceof", "int", "interface", "long", "new", "null", "package", "private", "protected", "public", "record", "return", "static", "String", "super", "switch", "this", "throw", "throws", "true", "try", "var", "void", "while");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    public Optional<Offer> suggest(String body, int caret) {
        if (caret < 0 || caret > body.length()) return Optional.empty();
        char fence = 0; int fenceSize = 0, blockStart = 0; boolean java = false;
        int offset = 0;
        for (String line : body.substring(0, caret).split("\n", -1)) {
            var match = FENCE.matcher(line);
            if (match.matches()) {
                String marks = match.group(1), info = match.group(2).strip();
                if (fence == 0) { fence = marks.charAt(0); fenceSize = marks.length(); java = info.equalsIgnoreCase("java"); blockStart = offset + line.length() + 1; }
                else if (marks.charAt(0) == fence && marks.length() >= fenceSize && info.isEmpty()) { fence = 0; java = false; }
            }
            offset += line.length() + 1;
        }
        if (!java || blockStart > caret) return Optional.empty();
        int start = caret; while (start > blockStart && Character.isJavaIdentifierPart(body.charAt(start - 1))) start--;
        String prefix = body.substring(start, caret); if (prefix.isEmpty()) return Optional.empty();
        String code = body.substring(blockStart, start);
        // Ignore strings and comments when choosing the trigger and extracting variables.
        if (!inCode(body.substring(blockStart, caret))) return Optional.empty();
        Map<String, Candidate> candidates = new LinkedHashMap<>();
        for (String word : KEYWORDS) if (word.startsWith(prefix) && !word.equals(prefix)) candidates.put(word, new Candidate(word, word));
        if ("sout".startsWith(prefix)) candidates.put("sout", new Candidate("sout · 标准输出", "System.out.println();"));
        if ("fori".startsWith(prefix)) candidates.put("fori", new Candidate("fori · 下标循环", "for (int i = 0; i < n; i++) {\n    \n}"));
        var vars = Pattern.compile("\\b(?:var|int|long|double|float|boolean|String|char|[A-Z][A-Za-z0-9_]*(?:<[^>\\n]+>)?)\\s+([A-Za-z_$][A-Za-z0-9_$]*)").matcher(code);
        while (vars.find()) { String name = vars.group(1); if (name.startsWith(prefix) && !name.equals(prefix)) candidates.put(name, new Candidate(name + " · 块内变量", name)); }
        if (candidates.isEmpty()) return Optional.empty();
        return Optional.of(new Offer(start, caret, body, List.copyOf(candidates.values())));
    }
    private boolean inCode(String code) {
        boolean line = false, block = false, string = false, character = false, escaped = false;
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i), next = i + 1 < code.length() ? code.charAt(i + 1) : 0;
            if (line) { if (c == '\n') line = false; continue; }
            if (block) { if (c == '*' && next == '/') { block = false; i++; } continue; }
            if (string || character) {
                if (escaped) escaped = false; else if (c == '\\') escaped = true;
                else if (string && c == '"') string = false; else if (character && c == '\'') character = false;
                continue;
            }
            if (c == '/' && next == '/') { line = true; i++; } else if (c == '/' && next == '*') { block = true; i++; }
            else if (c == '"') string = true; else if (c == '\'') character = true;
        }
        return !line && !block && !string && !character;
    }
    public String apply(Offer offer, Candidate candidate, String current, int caret) {
        if (!offer.body().equals(current) || caret != offer.end() || !offer.candidates().contains(candidate)) throw new IllegalArgumentException("补全候选已过期");
        return current.substring(0, offer.start()) + candidate.insertion() + current.substring(offer.end());
    }
}
