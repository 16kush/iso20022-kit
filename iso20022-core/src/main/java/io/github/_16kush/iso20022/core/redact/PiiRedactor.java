package io.github._16kush.iso20022.core.redact;

import io.github._16kush.iso20022.core.model.CanonicalEntry;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PiiRedactor {
    private static final int MAX_SNIPPET_LENGTH = 120;
    private static final String ELLIPSIS = "...";
    private static final String REDACTED = "[REDACTED]";
    private static final String MASK = "****";

    private static final Pattern INDEX_SUFFIX = Pattern.compile("\\[\\d+]");
    private static final Pattern LEAF_REDACT_TAG = Pattern.compile(
        "<((?:[A-Za-z_][A-Za-z0-9._-]*:)?)(IBAN|Nm|AdrLine|StrtNm|BldgNb|PstCd|TwnNm)(?:\\s(?:[^>/]|/(?!>))*)?>([^<]*)</\\1\\2\\s*>"
    );
    private static final Pattern XML_TAG = Pattern.compile(
        "<(/)?((?:[A-Za-z_][A-Za-z0-9._-]*:)?)([A-Za-z_][A-Za-z0-9._-]*)(?:\\s[^>]*)?>"
    );
    private static final Pattern BARE_IBAN_TOKEN = Pattern.compile(
        "\\b([A-Z]{2}\\d{2}[A-Z0-9]{11,30})\\b"
    );

    private static final Set<String> ACCOUNT_CONTAINER_NAMES = Set.of(
        "Othr", "CdtrAcct", "DbtrAcct", "Acct"
    );
    private static final Set<String> REDACTED_LEAF_NAMES = Set.of(
        "/Nm", "/AdrLine", "/StrtNm", "/BldgNb", "/PstCd", "/TwnNm"
    );
    private static final Set<String> REDACTED_BARE_NAMES = Set.of(
        "Nm", "AdrLine", "StrtNm", "BldgNb", "PstCd", "TwnNm"
    );

    public PiiRedactor() {
    }

    public boolean isSensitivePath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        String normalized = normalizePath(path);
        return isIbanPath(normalized)
            || isAccountIdPath(normalized)
            || isNameOrAddressPath(normalized);
    }

    public String redactValue(String path, String value) {
        if (value == null || path == null || path.isEmpty()) {
            return value;
        }
        String normalized = normalizePath(path);
        if (isIbanPath(normalized)) {
            return maskIban(value);
        }
        if (isAccountIdPath(normalized)) {
            return maskAccountId(value);
        }
        if (isNameOrAddressPath(normalized)) {
            return REDACTED;
        }
        return value;
    }

    public String redactSnippet(String path, String value) {
        String redacted = redactValue(path, value);
        if (redacted == null || redacted.length() <= MAX_SNIPPET_LENGTH) {
            return redacted;
        }
        return redacted.substring(0, MAX_SNIPPET_LENGTH - ELLIPSIS.length()) + ELLIPSIS;
    }

    public String redactXmlText(String xml) {
        if (xml == null || xml.isEmpty()) {
            return xml;
        }
        String maskedTags = redactLeafTags(xml);
        String maskedAccountIds = redactAccountIdsInContainers(maskedTags);
        return redactBareIbans(maskedAccountIds);
    }

    public CanonicalEntry redact(CanonicalEntry entry) {
        if (entry == null || !isSensitivePath(entry.path())) {
            return entry;
        }
        return new CanonicalEntry(
            entry.path(),
            redactValue(entry.path(), entry.value()),
            entry.attributes()
        );
    }

    private static String normalizePath(String path) {
        return INDEX_SUFFIX.matcher(path).replaceAll("");
    }

    private static boolean isIbanPath(String normalized) {
        return normalized.equals("IBAN") || normalized.endsWith("/IBAN");
    }

    private static boolean isAccountIdPath(String normalized) {
        if (normalized.equals("Othr/Id") || normalized.endsWith("/Othr/Id")) {
            return true;
        }
        if (!normalized.endsWith("/Id")) {
            return false;
        }
        return containsSegment(normalized, "CdtrAcct")
            || containsSegment(normalized, "DbtrAcct")
            || containsSegment(normalized, "Acct");
    }

    private static boolean containsSegment(String normalized, String segment) {
        return normalized.contains("/" + segment + "/") || normalized.startsWith(segment + "/");
    }

    private static boolean isNameOrAddressPath(String normalized) {
        if (REDACTED_BARE_NAMES.contains(normalized)) {
            return true;
        }
        for (String suffix : REDACTED_LEAF_NAMES) {
            if (normalized.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static String maskIban(String value) {
        String trimmed = value.trim();
        if (trimmed.length() <= 6) {
            return MASK;
        }
        return trimmed.substring(0, 2) + MASK + trimmed.substring(trimmed.length() - 4);
    }

    private static String maskAccountId(String value) {
        String trimmed = value.trim();
        if (trimmed.length() <= 4) {
            return MASK;
        }
        return MASK + trimmed.substring(trimmed.length() - 4);
    }

    private static String redactLeafTags(String input) {
        Matcher matcher = LEAF_REDACT_TAG.matcher(input);
        StringBuilder out = new StringBuilder(input.length());
        while (matcher.find()) {
            String full = matcher.group(0);
            String tagName = matcher.group(2);
            String content = matcher.group(3);
            String replacementValue = "IBAN".equals(tagName) ? maskIban(content) : REDACTED;
            int contentStart = matcher.start(3) - matcher.start(0);
            int contentEnd = matcher.end(3) - matcher.start(0);
            String replaced = full.substring(0, contentStart)
                + replacementValue
                + full.substring(contentEnd);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replaced));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String redactAccountIdsInContainers(String input) {
        Matcher matcher = XML_TAG.matcher(input);
        Deque<String> stack = new ArrayDeque<>();
        int containerDepth = 0;
        StringBuilder out = new StringBuilder(input.length());
        int cursor = 0;

        while (matcher.find()) {
            int tagStart = matcher.start();
            int tagEnd = matcher.end();
            boolean closing = matcher.group(1) != null;
            String prefix = matcher.group(2);
            String localName = matcher.group(3);
            boolean selfClosing = !closing && matcher.group(0).endsWith("/>");

            if (!closing && !selfClosing && containerDepth > 0 && "Id".equals(localName)) {
                int nextLt = input.indexOf('<', tagEnd);
                if (nextLt >= tagEnd) {
                    String expectedClosePrefix = "</" + prefix + "Id";
                    if (isMatchingClosingTag(input, nextLt, expectedClosePrefix)) {
                        int closeEnd = input.indexOf('>', nextLt);
                        out.append(input, cursor, tagEnd);
                        out.append(maskAccountId(input.substring(tagEnd, nextLt)));
                        out.append(input, nextLt, closeEnd + 1);
                        cursor = closeEnd + 1;
                        matcher.region(cursor, input.length());
                        continue;
                    }
                }
            }

            if (closing) {
                while (!stack.isEmpty()) {
                    String popped = stack.pop();
                    if (ACCOUNT_CONTAINER_NAMES.contains(popped)) {
                        containerDepth--;
                    }
                    if (popped.equals(localName)) {
                        break;
                    }
                }
            } else if (!selfClosing) {
                stack.push(localName);
                if (ACCOUNT_CONTAINER_NAMES.contains(localName)) {
                    containerDepth++;
                }
            }
        }

        if (cursor == 0) {
            return input;
        }
        out.append(input, cursor, input.length());
        return out.toString();
    }

    private static boolean isMatchingClosingTag(String input, int start, String expectedClosePrefix) {
        if (!input.startsWith(expectedClosePrefix, start)) {
            return false;
        }
        int idx = start + expectedClosePrefix.length();
        while (idx < input.length() && Character.isWhitespace(input.charAt(idx))) {
            idx++;
        }
        return idx < input.length() && input.charAt(idx) == '>';
    }

    private static String redactBareIbans(String input) {
        Matcher matcher = BARE_IBAN_TOKEN.matcher(input);
        StringBuilder out = new StringBuilder(input.length());
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(maskIban(matcher.group(1))));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
