package io.github._16kush.iso20022.core.rules;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

public final class PublicRules {

    private static final DateTimeFormatter STRICT_ISO_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_ISO_OFFSET_DATE_TIME =
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.withResolverStyle(ResolverStyle.STRICT);

    private static final List<IsoRule> ALL = List.of(
            // ISO 20022 message definitions for pacs.008, pacs.009, and pain.001.
            rule(
                    new RuleMetadata(
                            "ISO-MSG-001",
                            Severity.ERROR,
                            "Supported message namespace",
                            "ISO 20022 Message Definitions (pacs.008, pacs.009, pain.001)",
                            "Root element and namespace must match pacs.008, pacs.009, or pain.001."),
                    PublicRules::checkMessageNamespace),
            // ISO 20022 Max35Text on GrpHdr/MsgId.
            rule(
                    new RuleMetadata(
                            "ISO-HDR-001",
                            Severity.ERROR,
                            "Group header message identifier",
                            "ISO 20022 Max35Text (GrpHdr/MsgId)",
                            "GrpHdr/MsgId must be present, non-blank, and 1..35 characters."),
                    PublicRules::checkMsgId),
            // ISO 8601 / ISO 20022 ISODateTime requiring timezone offset or Z.
            rule(
                    new RuleMetadata(
                            "ISO-HDR-002",
                            Severity.ERROR,
                            "Group header creation timestamp",
                            "ISO 8601 / ISO 20022 ISODateTime (GrpHdr/CreDtTm)",
                            "GrpHdr/CreDtTm must be a valid ISO 8601 date-time with offset or Z."),
                    PublicRules::checkCreDtTm),
            // ISO 20022 Max15NumericText transaction count invariant.
            rule(
                    new RuleMetadata(
                            "ISO-HDR-003",
                            Severity.ERROR,
                            "Transaction count matches legs",
                            "ISO 20022 Max15NumericText (NbOfTxs)",
                            "NbOfTxs must be a positive integer matching CdtTrfTxInf leg count."),
                    PublicRules::checkNbOfTxs),
            // ISO 20022 DecimalNumber control sum invariant.
            rule(
                    new RuleMetadata(
                            "ISO-HDR-004",
                            Severity.ERROR,
                            "Control sum matches transaction amounts",
                            "ISO 20022 DecimalNumber (CtrlSum)",
                            "CtrlSum must equal the exact decimal sum of transaction amounts."),
                    PublicRules::checkCtrlSum),
            // ISO 13616-1 / ISO 13616-2 IBAN structure, country length, and mod-97 check digits.
            rule(
                    new RuleMetadata(
                            "ISO-IBAN-001",
                            Severity.ERROR,
                            "Valid ISO 13616 IBAN",
                            "ISO 13616-1 / ISO 13616-2 (IBAN)",
                            "IBAN must match format, country length, and mod-97 check digits."),
                    PublicRules::checkIban),
            // ISO 9362 Business Identifier Code (BIC).
            rule(
                    new RuleMetadata(
                            "ISO-BIC-001",
                            Severity.ERROR,
                            "Valid ISO 9362 BIC",
                            "ISO 9362 (BIC)",
                            "BICFI/BIC must be 8 or 11 characters with a valid ISO 3166 country code."),
                    PublicRules::checkBic),
            // ISO 17442 LEI with ISO 7064 mod-97-10 check digits.
            rule(
                    new RuleMetadata(
                            "ISO-LEI-001",
                            Severity.ERROR,
                            "Valid ISO 17442 LEI",
                            "ISO 17442 / ISO 7064 Mod 97-10 (LEI)",
                            "LEI must be 20 characters and satisfy ISO 7064 mod-97-10."),
                    PublicRules::checkLei),
            // ISO 4217 currency code registry check on Ccy attributes.
            rule(
                    new RuleMetadata(
                            "ISO-CCY-001",
                            Severity.ERROR,
                            "Valid ISO 4217 currency code",
                            "ISO 4217 (Currency Codes)",
                            "Every Ccy attribute must be a valid ISO 4217 currency code."),
                    PublicRules::checkCurrencyCode),
            // ISO 4217 minor-unit fractional digit exponent check.
            rule(
                    new RuleMetadata(
                            "ISO-CCY-002",
                            Severity.ERROR,
                            "ISO 4217 minor-unit precision",
                            "ISO 4217 (Minor Unit Exponent)",
                            "Amount fractional digits must not exceed the currency minor-unit exponent."),
                    PublicRules::checkCurrencyPrecision),
            // ISO 20022 monetary amount plain decimal format and strict positivity.
            rule(
                    new RuleMetadata(
                            "ISO-AMT-001",
                            Severity.ERROR,
                            "Positive plain decimal amount",
                            "ISO 20022 ActiveOrHistoricCurrencyAndAmount / DecimalNumber",
                            "Amounts must be plain decimals strictly greater than zero."),
                    PublicRules::checkAmountFormat),
            // RFC 9562 / ISO 20022 UUIDv4Identifier format for UETR.
            rule(
                    new RuleMetadata(
                            "ISO-UETR-001",
                            Severity.ERROR,
                            "Valid RFC 9562 UUIDv4 UETR",
                            "RFC 9562 / ISO 20022 UUIDv4Identifier (UETR)",
                            "UETR must be a lowercase canonical UUIDv4 string."),
                    PublicRules::checkUetr),
            // ISO 8601 / ISO 20022 ISODate strict calendar validation.
            rule(
                    new RuleMetadata(
                            "ISO-DT-001",
                            Severity.ERROR,
                            "Valid ISO 8601 calendar date",
                            "ISO 8601 / ISO 20022 ISODate",
                            "Settlement and requested execution dates must be valid YYYY-MM-DD dates."),
                    PublicRules::checkDates),
            // ISO 20022 Max35Text for payment/transaction identifiers.
            rule(
                    new RuleMetadata(
                            "ISO-TX-001",
                            Severity.ERROR,
                            "Transaction identifier presence and length",
                            "ISO 20022 Max35Text (EndToEndId, InstrId, TxId)",
                            "EndToEndId must exist per leg; transaction IDs must be non-blank and 1..35 chars."),
                    PublicRules::checkTransactionIds),
            // ISO 20022 control sum semantics across mixed currencies.
            rule(
                    new RuleMetadata(
                            "ISO-CCY-003",
                            Severity.WARNING,
                            "Control sum spans mixed currencies",
                            "ISO 20022 Control Sum Semantics (CtrlSum)",
                            "Warn when a CtrlSum covers transaction amounts with multiple distinct currencies."),
                    PublicRules::checkMixedCurrencyCtrlSum));

    private PublicRules() {}

    public static List<IsoRule> all() {
        return ALL;
    }

    private static IsoRule rule(
            RuleMetadata metadata, Function<CanonicalDocument, List<Violation>> evaluator) {
        return new IsoRule() {
            @Override
            public RuleMetadata metadata() {
                return metadata;
            }

            @Override
            public List<Violation> evaluate(CanonicalDocument document) {
                return evaluator.apply(document);
            }
        };
    }

    private static List<Violation> checkMessageNamespace(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(0).metadata();
        List<Violation> out = new ArrayList<>();
        if (document.messageType().isEmpty()) {
            out.add(RuleSupport.violation(
                    meta,
                    "/Document",
                    "Unsupported or missing ISO 20022 namespace; expected pacs.008, pacs.009, or pain.001",
                    document.namespaceUri()));
        }
        if (!document.entries().isEmpty()) {
            String root = RuleSupport.rootName(document.entries().get(0).path());
            if (!root.isEmpty() && !"Document".equals(root)) {
                out.add(RuleSupport.violation(
                        meta,
                        "/" + root,
                        "Expected root element Document",
                        root));
            }
        }
        return out;
    }

    private static List<Violation> checkMsgId(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(1).metadata();
        List<CanonicalEntry> entries = RuleSupport.grpHdrChildren(document, "MsgId");
        if (entries.isEmpty()) {
            return List.of(RuleSupport.violation(
                    meta,
                    RuleSupport.grpHdrBasePath(document) + "/MsgId",
                    "Missing required GrpHdr/MsgId",
                    ""));
        }
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : entries) {
            String value = entry.value();
            if (value.isBlank()) {
                out.add(RuleSupport.violation(meta, entry.path(), "GrpHdr/MsgId must not be blank", value));
            } else if (value.codePointCount(0, value.length()) > 35) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "GrpHdr/MsgId exceeds ISO 20022 Max35Text length (35)",
                        value));
            }
        }
        return out;
    }

    private static List<Violation> checkCreDtTm(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(2).metadata();
        List<CanonicalEntry> entries = RuleSupport.grpHdrChildren(document, "CreDtTm");
        if (entries.isEmpty()) {
            return List.of(RuleSupport.violation(
                    meta,
                    RuleSupport.grpHdrBasePath(document) + "/CreDtTm",
                    "Missing required GrpHdr/CreDtTm",
                    ""));
        }
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : entries) {
            String value = entry.value();
            try {
                OffsetDateTime.parse(value, STRICT_ISO_OFFSET_DATE_TIME);
            } catch (DateTimeParseException ex) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "GrpHdr/CreDtTm must be a valid ISO 8601 date-time with timezone offset or Z",
                        value));
            }
        }
        return out;
    }

    private static List<Violation> checkNbOfTxs(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(3).metadata();
        List<Violation> out = new ArrayList<>();
        int totalLegs = RuleSupport.legPrefixes(document, null).size();
        List<CanonicalEntry> headerEntries = RuleSupport.grpHdrChildren(document, "NbOfTxs");
        if (headerEntries.isEmpty()) {
            out.add(RuleSupport.violation(
                    meta,
                    RuleSupport.grpHdrBasePath(document) + "/NbOfTxs",
                    "Missing required GrpHdr/NbOfTxs",
                    ""));
        } else {
            for (CanonicalEntry entry : headerEntries) {
                validateNbOfTxsEntry(meta, entry, totalLegs, "GrpHdr/NbOfTxs", out);
            }
        }
        if (document.messageType().orElse(null) == MessageType.PAIN_001) {
            for (String pmtInf : RuleSupport.pmtInfPrefixes(document)) {
                int blockLegs = RuleSupport.legPrefixes(document, pmtInf).size();
                for (CanonicalEntry entry : RuleSupport.directChildren(document, pmtInf, "NbOfTxs")) {
                    validateNbOfTxsEntry(meta, entry, blockLegs, "PmtInf/NbOfTxs", out);
                }
            }
        }
        return out;
    }

    private static void validateNbOfTxsEntry(
            RuleMetadata meta,
            CanonicalEntry entry,
            int expectedCount,
            String label,
            List<Violation> out) {
        String raw = entry.value();
        if (!RuleSupport.POSITIVE_INTEGER.matcher(raw).matches()) {
            out.add(RuleSupport.violation(
                    meta, entry.path(), label + " must be a positive integer", raw));
            return;
        }
        if (raw.length() > 15) {
            out.add(RuleSupport.violation(
                    meta, entry.path(), label + " exceeds ISO 20022 Max15NumericText length (15)", raw));
            return;
        }
        BigInteger declared = new BigInteger(raw);
        if (!declared.equals(BigInteger.valueOf(expectedCount))) {
            out.add(RuleSupport.violation(
                    meta,
                    entry.path(),
                    label + " does not match CdtTrfTxInf leg count (expected " + expectedCount + ")",
                    raw));
        }
    }

    private static List<Violation> checkCtrlSum(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(4).metadata();
        MessageType messageType = document.messageType().orElse(null);
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : RuleSupport.grpHdrChildren(document, "CtrlSum")) {
            evaluateCtrlSumScope(document, meta, entry, null, messageType, out);
        }
        if (messageType == MessageType.PAIN_001) {
            for (String pmtInf : RuleSupport.pmtInfPrefixes(document)) {
                for (CanonicalEntry entry : RuleSupport.directChildren(document, pmtInf, "CtrlSum")) {
                    evaluateCtrlSumScope(document, meta, entry, pmtInf, messageType, out);
                }
            }
        }
        return out;
    }

    private static void evaluateCtrlSumScope(
            CanonicalDocument document,
            RuleMetadata meta,
            CanonicalEntry ctrlSumEntry,
            String scopePrefix,
            MessageType messageType,
            List<Violation> out) {
        Optional<BigDecimal> declaredOpt = RuleSupport.parsePlainDecimal(ctrlSumEntry.value());
        if (declaredOpt.isEmpty()) {
            return;
        }
        int legCount = RuleSupport.legPrefixes(document, scopePrefix).size();
        List<CanonicalEntry> amountEntries =
                RuleSupport.scopeAmountEntries(document, scopePrefix, messageType);
        if (legCount == 0 || amountEntries.size() != legCount) {
            return;
        }
        Set<String> currencies = new TreeSet<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (CanonicalEntry amountEntry : amountEntries) {
            Optional<BigDecimal> legAmount = RuleSupport.parsePlainDecimal(amountEntry.value());
            if (legAmount.isEmpty()) {
                return;
            }
            String ccy = amountEntry.attributes().get("Ccy");
            if (ccy != null && !ccy.isBlank()) {
                currencies.add(ccy);
            }
            sum = sum.add(legAmount.get());
        }
        if (currencies.size() > 1) {
            return;
        }
        if (declaredOpt.get().compareTo(sum) != 0) {
            out.add(RuleSupport.violation(
                    meta,
                    ctrlSumEntry.path(),
                    "CtrlSum does not match exact sum of transaction amounts (computed "
                            + sum.toPlainString()
                            + ")",
                    ctrlSumEntry.value()));
        }
    }

    private static List<Violation> checkIban(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(5).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (!"IBAN".equals(RuleSupport.leafName(entry.path()))) {
                continue;
            }
            String value = entry.value();
            if (!RuleSupport.IBAN_FORMAT.matcher(value).matches()) {
                out.add(RuleSupport.violation(meta, entry.path(), "Invalid IBAN format", value));
                continue;
            }
            String country = value.substring(0, 2);
            Integer expectedLength = RuleSupport.IBAN_LENGTHS.get(country);
            if (expectedLength == null) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "Country code is not in the ISO 13616 IBAN registry",
                        value));
                continue;
            }
            if (value.length() != expectedLength) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "Invalid IBAN length for country " + country + " (expected " + expectedLength + ")",
                        value));
                continue;
            }
            String rearranged = value.substring(4) + value.substring(0, 4);
            if (RuleSupport.mod97(rearranged) != 1) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), "Invalid IBAN mod-97 check digits", value));
            }
        }
        return out;
    }

    private static List<Violation> checkBic(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(6).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            String leaf = RuleSupport.leafName(entry.path());
            if (!"BICFI".equals(leaf) && !"BIC".equals(leaf)) {
                continue;
            }
            String value = entry.value();
            if (!RuleSupport.BIC_FORMAT.matcher(value).matches()) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), "Invalid ISO 9362 BIC format (expected 8 or 11 chars)", value));
                continue;
            }
            String country = value.substring(4, 6);
            if (!RuleSupport.ISO_COUNTRIES.contains(country)) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), "BIC contains invalid ISO 3166 country code: " + country, value));
            }
        }
        return out;
    }

    private static List<Violation> checkLei(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(7).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (!"LEI".equals(RuleSupport.leafName(entry.path()))) {
                continue;
            }
            String value = entry.value();
            if (!RuleSupport.LEI_FORMAT.matcher(value).matches()) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), "Invalid ISO 17442 LEI format (expected 20 chars)", value));
                continue;
            }
            if (RuleSupport.mod97(value) != 1) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), "Invalid LEI ISO 7064 mod-97-10 check digits", value));
            }
        }
        return out;
    }

    private static List<Violation> checkCurrencyCode(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(8).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            String ccy = entry.attributes().get("Ccy");
            if (ccy == null) {
                continue;
            }
            if (!RuleSupport.ISO_CURRENCIES.containsKey(ccy)) {
                out.add(RuleSupport.violation(
                        meta, entry.path() + "/@Ccy", "Invalid ISO 4217 currency code", ccy));
            }
        }
        return out;
    }

    private static List<Violation> checkCurrencyPrecision(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(9).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            String ccy = entry.attributes().get("Ccy");
            if (ccy == null) {
                continue;
            }
            Currency currency = RuleSupport.ISO_CURRENCIES.get(ccy);
            if (currency == null) {
                continue;
            }
            int maxFractionDigits = currency.getDefaultFractionDigits();
            if (maxFractionDigits < 0) {
                continue;
            }
            String raw = entry.value();
            if (!RuleSupport.PLAIN_DECIMAL.matcher(raw).matches()) {
                continue;
            }
            if (RuleSupport.fractionDigits(raw) > maxFractionDigits) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "Amount exceeds ISO 4217 minor-unit precision for "
                                + ccy
                                + " (max "
                                + maxFractionDigits
                                + " decimals)",
                        raw + " " + ccy));
            }
        }
        return out;
    }

    private static List<Violation> checkAmountFormat(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(10).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (!RuleSupport.isAmountPath(entry.path())) {
                continue;
            }
            String raw = entry.value();
            Optional<BigDecimal> parsed = RuleSupport.parsePlainDecimal(raw);
            if (parsed.isEmpty()) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "Invalid monetary amount format; expected plain positive decimal",
                        raw));
            } else if (parsed.get().compareTo(BigDecimal.ZERO) <= 0) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "Monetary amount must be strictly greater than zero",
                        raw));
            }
        }
        return out;
    }

    private static List<Violation> checkUetr(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(11).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            if (!"UETR".equals(RuleSupport.leafName(entry.path()))) {
                continue;
            }
            String value = entry.value();
            if (!RuleSupport.UUID_V4_LOWER.matcher(value).matches()) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        "UETR must be a lowercase RFC 9562 UUIDv4 identifier",
                        value));
            }
        }
        return out;
    }

    private static List<Violation> checkDates(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(12).metadata();
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : document.entries()) {
            String path = entry.path();
            if (!"IntrBkSttlmDt".equals(RuleSupport.leafName(path))
                    && !RuleSupport.endsWithSegments(path, "ReqdExctnDt", "Dt")) {
                continue;
            }
            String value = entry.value();
            if (!RuleSupport.ISO_DATE.matcher(value).matches()) {
                out.add(RuleSupport.violation(
                        meta, path, "Date must use strict ISO 8601 YYYY-MM-DD format", value));
                continue;
            }
            try {
                LocalDate.parse(value, STRICT_ISO_DATE);
            } catch (DateTimeParseException ex) {
                out.add(RuleSupport.violation(
                        meta, path, "Invalid calendar date", value));
            }
        }
        return out;
    }

    private static List<Violation> checkTransactionIds(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(13).metadata();
        List<Violation> out = new ArrayList<>();
        for (String leg : RuleSupport.legPrefixes(document, null)) {
            Optional<CanonicalEntry> endToEnd =
                    RuleSupport.directChild(document, leg + "/PmtId", "EndToEndId");
            if (endToEnd.isEmpty()) {
                out.add(RuleSupport.violation(
                        meta,
                        leg + "/PmtId/EndToEndId",
                        "Missing required EndToEndId in CdtTrfTxInf leg",
                        ""));
            }
        }
        for (CanonicalEntry entry : document.entries()) {
            String leaf = RuleSupport.leafName(entry.path());
            if (!"EndToEndId".equals(leaf) && !"InstrId".equals(leaf) && !"TxId".equals(leaf)) {
                continue;
            }
            String value = entry.value();
            if (value.isBlank()) {
                out.add(RuleSupport.violation(
                        meta, entry.path(), leaf + " must not be blank", value));
            } else if (value.codePointCount(0, value.length()) > 35) {
                out.add(RuleSupport.violation(
                        meta,
                        entry.path(),
                        leaf + " exceeds ISO 20022 Max35Text length (35)",
                        value));
            }
        }
        return out;
    }

    private static List<Violation> checkMixedCurrencyCtrlSum(CanonicalDocument document) {
        RuleMetadata meta = ALL.get(14).metadata();
        MessageType messageType = document.messageType().orElse(null);
        List<Violation> out = new ArrayList<>();
        for (CanonicalEntry entry : RuleSupport.grpHdrChildren(document, "CtrlSum")) {
            evaluateMixedCurrencyScope(document, meta, entry, null, messageType, out);
        }
        if (messageType == MessageType.PAIN_001) {
            for (String pmtInf : RuleSupport.pmtInfPrefixes(document)) {
                for (CanonicalEntry entry : RuleSupport.directChildren(document, pmtInf, "CtrlSum")) {
                    evaluateMixedCurrencyScope(document, meta, entry, pmtInf, messageType, out);
                }
            }
        }
        return out;
    }

    private static void evaluateMixedCurrencyScope(
            CanonicalDocument document,
            RuleMetadata meta,
            CanonicalEntry ctrlSumEntry,
            String scopePrefix,
            MessageType messageType,
            List<Violation> out) {
        Set<String> currencies = new TreeSet<>();
        for (CanonicalEntry amountEntry :
                RuleSupport.scopeAmountEntries(document, scopePrefix, messageType)) {
            String ccy = amountEntry.attributes().get("Ccy");
            if (ccy != null && !ccy.isBlank()) {
                currencies.add(ccy);
            }
        }
        if (currencies.size() > 1) {
            out.add(RuleSupport.violation(
                    meta,
                    ctrlSumEntry.path(),
                    "CtrlSum spans multiple currencies: " + String.join(", ", currencies),
                    ctrlSumEntry.value()));
        }
    }
}
