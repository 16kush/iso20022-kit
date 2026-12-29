package io.github._16kush.iso20022.core.rules;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

final class RuleSupport {

    static final Pattern PLAIN_DECIMAL = Pattern.compile("^\\d+(\\.\\d+)?$");
    static final Pattern POSITIVE_INTEGER = Pattern.compile("^[1-9]\\d*$");
    static final Pattern IBAN_FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");
    static final Pattern BIC_FORMAT = Pattern.compile("^[A-Z]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?$");
    static final Pattern LEI_FORMAT = Pattern.compile("^[A-Z0-9]{18}[0-9]{2}$");
    static final Pattern UUID_V4_LOWER =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");
    static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    static final Set<String> ISO_COUNTRIES = Set.of(Locale.getISOCountries());
    static final Map<String, Currency> ISO_CURRENCIES = buildCurrencyMap();

    // Public ISO 13616 IBAN Registry country lengths.
    static final Map<String, Integer> IBAN_LENGTHS = Map.ofEntries(
            Map.entry("AD", 24), Map.entry("AE", 23), Map.entry("AL", 28), Map.entry("AT", 20),
            Map.entry("AZ", 28), Map.entry("BA", 20), Map.entry("BE", 16), Map.entry("BG", 22),
            Map.entry("BH", 22), Map.entry("BR", 29), Map.entry("BY", 28), Map.entry("CH", 21),
            Map.entry("CR", 22), Map.entry("CY", 28), Map.entry("CZ", 24), Map.entry("DE", 22),
            Map.entry("DK", 18), Map.entry("DO", 28), Map.entry("EE", 20), Map.entry("EG", 29),
            Map.entry("ES", 24), Map.entry("FI", 18), Map.entry("FO", 18), Map.entry("FR", 27),
            Map.entry("GB", 22), Map.entry("GE", 22), Map.entry("GI", 23), Map.entry("GL", 18),
            Map.entry("GR", 27), Map.entry("GT", 28), Map.entry("HR", 21), Map.entry("HU", 28),
            Map.entry("IE", 22), Map.entry("IL", 23), Map.entry("IQ", 23), Map.entry("IS", 26),
            Map.entry("IT", 27), Map.entry("JO", 30), Map.entry("KW", 30), Map.entry("KZ", 20),
            Map.entry("LB", 28), Map.entry("LC", 32), Map.entry("LI", 21), Map.entry("LT", 20),
            Map.entry("LU", 20), Map.entry("LV", 21), Map.entry("LY", 25), Map.entry("MC", 27),
            Map.entry("MD", 24), Map.entry("ME", 22), Map.entry("MK", 19), Map.entry("MR", 27),
            Map.entry("MT", 31), Map.entry("MU", 30), Map.entry("NL", 18), Map.entry("NO", 15),
            Map.entry("PK", 24), Map.entry("PL", 28), Map.entry("PS", 29), Map.entry("PT", 25),
            Map.entry("QA", 29), Map.entry("RO", 24), Map.entry("RS", 22), Map.entry("SA", 24),
            Map.entry("SC", 31), Map.entry("SD", 18), Map.entry("SE", 24), Map.entry("SI", 19),
            Map.entry("SK", 24), Map.entry("SM", 27), Map.entry("ST", 25), Map.entry("SV", 28),
            Map.entry("TL", 23), Map.entry("TN", 24), Map.entry("TR", 26), Map.entry("UA", 29),
            Map.entry("VA", 22), Map.entry("VG", 24), Map.entry("XK", 20));

    private RuleSupport() {}

    private static Map<String, Currency> buildCurrencyMap() {
        Map<String, Currency> map = new LinkedHashMap<>();
        for (Currency currency : Currency.getAvailableCurrencies()) {
            map.put(currency.getCurrencyCode(), currency);
        }
        return Map.copyOf(map);
    }

    static String[] rawSegments(String path) {
        String normalized = path.startsWith("/") ? path.substring(1) : path;
        if (normalized.isEmpty()) {
            return new String[0];
        }
        return normalized.split("/");
    }

    static String stripIndex(String segment) {
        int bracket = segment.indexOf('[');
        return bracket >= 0 ? segment.substring(0, bracket) : segment;
    }

    static String leafName(String path) {
        String[] segments = rawSegments(path);
        return segments.length == 0 ? "" : stripIndex(segments[segments.length - 1]);
    }

    static String rootName(String path) {
        String[] segments = rawSegments(path);
        return segments.length == 0 ? "" : stripIndex(segments[0]);
    }

    static boolean endsWithSegments(String path, String... expected) {
        String[] segments = rawSegments(path);
        if (segments.length < expected.length) {
            return false;
        }
        int offset = segments.length - expected.length;
        for (int i = 0; i < expected.length; i++) {
            if (!stripIndex(segments[offset + i]).equals(expected[i])) {
                return false;
            }
        }
        return true;
    }

    static Optional<String> prefixUpTo(String path, String targetSegment) {
        String[] segments = rawSegments(path);
        StringBuilder sb = new StringBuilder();
        for (String segment : segments) {
            sb.append('/').append(segment);
            if (stripIndex(segment).equals(targetSegment)) {
                return Optional.of(sb.toString());
            }
        }
        return Optional.empty();
    }

    static String grpHdrBasePath(CanonicalDocument document) {
        for (CanonicalEntry entry : document.entries()) {
            Optional<String> prefix = prefixUpTo(entry.path(), "GrpHdr");
            if (prefix.isPresent()) {
                return prefix.get();
            }
        }
        return "/Document/GrpHdr";
    }

    static List<CanonicalEntry> grpHdrChildren(CanonicalDocument document, String childName) {
        List<CanonicalEntry> result = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (endsWithSegments(entry.path(), "GrpHdr", childName)) {
                result.add(entry);
            }
        }
        return result;
    }

    static Set<String> legPrefixes(CanonicalDocument document, String scopePrefix) {
        Set<String> legs = new LinkedHashSet<>();
        for (CanonicalEntry entry : document.entries()) {
            if (scopePrefix != null && !isUnder(entry.path(), scopePrefix)) {
                continue;
            }
            prefixUpTo(entry.path(), "CdtTrfTxInf").ifPresent(legs::add);
        }
        return legs;
    }

    static Set<String> pmtInfPrefixes(CanonicalDocument document) {
        Set<String> blocks = new LinkedHashSet<>();
        for (CanonicalEntry entry : document.entries()) {
            prefixUpTo(entry.path(), "PmtInf").ifPresent(blocks::add);
        }
        return blocks;
    }

    static Optional<CanonicalEntry> directChild(
            CanonicalDocument document, String parentPrefix, String childName) {
        for (CanonicalEntry entry : document.entries()) {
            if (isDirectChild(entry.path(), parentPrefix, childName)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    static List<CanonicalEntry> directChildren(
            CanonicalDocument document, String parentPrefix, String childName) {
        List<CanonicalEntry> matches = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (isDirectChild(entry.path(), parentPrefix, childName)) {
                matches.add(entry);
            }
        }
        return matches;
    }

    static boolean isUnder(String path, String prefix) {
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        String normalizedPrefix = prefix.startsWith("/") ? prefix : "/" + prefix;
        return normalizedPath.equals(normalizedPrefix)
                || normalizedPath.startsWith(normalizedPrefix + "/");
    }

    private static boolean isDirectChild(String path, String parentPrefix, String childName) {
        if (!isUnder(path, parentPrefix)) {
            return false;
        }
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        String normalizedPrefix = parentPrefix.startsWith("/") ? parentPrefix : "/" + parentPrefix;
        if (normalizedPath.length() <= normalizedPrefix.length() + 1) {
            return false;
        }
        String remainder = normalizedPath.substring(normalizedPrefix.length() + 1);
        return remainder.indexOf('/') < 0 && stripIndex(remainder).equals(childName);
    }

    static Optional<CanonicalEntry> legAmountEntry(
            CanonicalDocument document, String legPrefix, MessageType messageType) {
        if (messageType == MessageType.PAIN_001) {
            for (CanonicalEntry entry : document.entries()) {
                if (isUnder(entry.path(), legPrefix)
                        && (endsWithSegments(entry.path(), "CdtTrfTxInf", "Amt", "InstdAmt")
                                || endsWithSegments(entry.path(), "CdtTrfTxInf", "Amt", "EqvtAmt", "Amt"))) {
                    return Optional.of(entry);
                }
            }
            return Optional.empty();
        }
        return directChild(document, legPrefix, "IntrBkSttlmAmt");
    }

    static List<CanonicalEntry> scopeAmountEntries(
            CanonicalDocument document, String scopePrefix, MessageType messageType) {
        Set<String> legs = legPrefixes(document, scopePrefix);
        List<CanonicalEntry> amounts = new ArrayList<>();
        for (String leg : legs) {
            legAmountEntry(document, leg, messageType).ifPresent(amounts::add);
        }
        return amounts;
    }

    static boolean isAmountPath(String path) {
        String leaf = leafName(path);
        return "IntrBkSttlmAmt".equals(leaf)
                || "InstdAmt".equals(leaf)
                || "CtrlSum".equals(leaf)
                || "TtlIntrBkSttlmAmt".equals(leaf)
                || endsWithSegments(path, "EqvtAmt", "Amt");
    }

    static Optional<BigDecimal> parsePlainDecimal(String raw) {
        if (raw == null || !PLAIN_DECIMAL.matcher(raw).matches()) {
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(raw));
    }

    static int fractionDigits(String plainDecimal) {
        int dot = plainDecimal.indexOf('.');
        return dot < 0 ? 0 : plainDecimal.length() - dot - 1;
    }

    // Streaming ISO 7064 mod-97 over uppercase ASCII letters (A=10..Z=35) and digits.
    static int mod97(String alphanumeric) {
        int remainder = 0;
        for (int i = 0; i < alphanumeric.length(); i++) {
            char ch = alphanumeric.charAt(i);
            if (ch >= '0' && ch <= '9') {
                remainder = (remainder * 10 + (ch - '0')) % 97;
            } else if (ch >= 'A' && ch <= 'Z') {
                remainder = (remainder * 100 + (ch - 'A' + 10)) % 97;
            } else {
                return -1;
            }
        }
        return remainder;
    }

    static Violation violation(RuleMetadata meta, String xpath, String message, String snippet) {
        return new Violation(meta.id(), meta.severity(), xpath, message, snippet, meta.specReference());
    }
}
