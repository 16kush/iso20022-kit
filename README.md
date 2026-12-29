# iso20022-kit

A compact, zero-Docker Java 21 Maven library and CLI for validating and semantically diffing ISO 20022 XML payments (`pacs.008`, `pacs.009`, and `pain.001`). It combines an XXE-hardened parser, canonical path extraction preserving repeated-element multiplicity and raw decimal text, volatile-field semantic diff, PII redaction, an AssertJ matcher, and 15 public invariant rules.

Status: v1 is complete across all three modules. FIX, `camt.053`, and fixture mutation are intentionally out of scope for v1. Not yet published to Maven Central.

## Build and test

Requires Java 21 and Maven. No Docker or external services needed.

```bash
mvn -B -ntp test
mvn -B -ntp -DskipTests package
```

Verified locally:

- `mvn -B -ntp test`: BUILD SUCCESS (6.599 s) — 72 tests run, 0 failures, 0 errors, 0 skipped
  - `iso20022-core`: 58
  - `iso20022-assertj`: 6
  - `iso20022-cli`: 8
- `mvn -B -ntp -DskipTests package`: BUILD SUCCESS (3.203 s) — produces `iso20022-cli/target/iso20022-cli.jar`
- Size: 2,959 SLOC (3,352 total lines) of main Java across 27 files; 1,799 SLOC (2,043 total lines) of test Java across 9 files.

## Usage

### Validate (CLI)

```bash
java -jar iso20022-cli/target/iso20022-cli.jar validate \
  --format sarif \
  --redact-pii \
  --xsd-dir /path/to/schemas \
  --xsd-manifest /path/to/schemas.sha256 \
  payment.xml
```

Flags:

- `--format text|json|sarif` (default `text`)
- `--xsd-dir <dir>` (optional local directory of `*.xsd` files)
- `--xsd-manifest <sha256-file>` (optional SHA-256 pin file for `--xsd-dir`)
- `--redact-pii` (masks IBANs, account IDs, party names, and postal address lines)

Exit codes: `0` clean, `2` violations found, `1` I/O, XML/XXE parse, or XSD/manifest error.

### Semantic diff (CLI)

```bash
java -jar iso20022-cli/target/iso20022-cli.jar diff \
  --volatile-config volatile.yaml \
  --ignore '**/UETR' \
  --strict-scale \
  --redact-pii \
  expected.xml actual.xml
```

Flags:

- `--format text|json` (default `text`)
- `--volatile-config <yaml>` (loaded with SnakeYAML `SafeConstructor`; optional `volatilePaths` list)
- `--ignore <pattern>` (repeatable; exact path, leaf name, suffix, `*`, `**`, `[*]`)
- `--strict-scale` (default, distinguishes `100.0` vs `100.00`) or `--normalized-scale` (mutually exclusive)
- `--redact-pii`

Exit codes: `0` equal, `2` differences found, `1` I/O, XML/XXE parse, or YAML config error.

### Sample CLI output

Captured against `iso20022-cli/target/iso20022-cli.jar`:

```text
$ java -jar iso20022-cli/target/iso20022-cli.jar validate --format text --redact-pii iso20022-core/src/test/resources/fixtures/pacs008-usd-3-decimals.xml iso20022-core/src/test/resources/fixtures/pacs008-bad-iban-mod97.xml
iso20022-core/src/test/resources/fixtures/pacs008-usd-3-decimals.xml: 1 violation(s)
  [ERROR] ISO-CCY-002 /Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt: Amount exceeds ISO 4217 minor-unit precision for USD (max 2 decimals) | snippet: 100.123 USD (ISO 4217 (Minor Unit Exponent))
iso20022-core/src/test/resources/fixtures/pacs008-bad-iban-mod97.xml: 1 violation(s)
  [ERROR] ISO-IBAN-001 /Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/DbtrAcct/Id/IBAN: Invalid IBAN mod-97 check digits | snippet: DE****0300 (ISO 13616-1 / ISO 13616-2 (IBAN))
FAIL: 2 violation(s) across 2 of 2 file(s).
# exit 2

$ java -jar iso20022-cli/target/iso20022-cli.jar diff --volatile-config volatile.yaml --strict-scale a.xml b.xml
DIFF (mode=STRICT_SCALE, deltas=1, ignoredPaths=2)
Diff mode: STRICT_SCALE | deltas: 1 | ignored: 2
Ignored paths: /Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm, /Document/FIToFICstmrCdtTrf/GrpHdr/MsgId
CHANGED /Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt: expected=100.0, actual=100.00
# exit 2

$ java -jar iso20022-cli/target/iso20022-cli.jar diff --volatile-config volatile.yaml --normalized-scale a.xml b.xml
EQUAL (mode=NORMALIZED_SCALE, ignoredPaths=2)
# exit 0
```

### AssertJ assertions

```java
import static io.github._16kush.iso20022.assertj.Iso20022Assertions.assertThatIso;

assertThatIso(actualXml)
        .hasMessageType(MessageType.PACS_008)
        .hasNoViolations()
        .ignoringVolatilePaths("MsgId", "CreDtTm", "**/UETR")
        .strictScale()
        .redactingPii()
        .isSemanticallyEqualTo(expectedXml);
```

## Modules

- `iso20022-core`: hardened DOM/StAX factories (`HardenedXmlParser`), optional SHA-256-pinned `XsdValidator`, canonical path model (`CanonicalDocument`, `CanonicalEntry`, `CanonicalExtractor`), `SemanticDiff` and `VolatilePathConfig`, `PiiRedactor`, and the 15 public rules (`PublicRules`, `RuleEngine`).
- `iso20022-assertj`: fluent `IsoDocumentAssert` wrapper around `iso20022-core`.
- `iso20022-cli`: Picocli CLI (`validate`, `diff`) with text, JSON, and SARIF 2.1.0 output, packaged as a shaded jar.

## Rules

All 15 built-in rules check public ISO or RFC invariants only. Optional schema validation adds `ISO-XSD-001` when `--xsd-dir` is supplied.

| Rule ID | Severity | Check | Spec reference |
|---|---|---|---|
| `ISO-MSG-001` | ERROR | Root element and namespace match `pacs.008`, `pacs.009`, or `pain.001` | ISO 20022 Message Definitions (`pacs.008`, `pacs.009`, `pain.001`) |
| `ISO-HDR-001` | ERROR | `GrpHdr/MsgId` present, non-blank, 1..35 chars | ISO 20022 `Max35Text` (`GrpHdr/MsgId`) |
| `ISO-HDR-002` | ERROR | `GrpHdr/CreDtTm` valid date-time with timezone offset or `Z` | ISO 8601 / ISO 20022 `ISODateTime` (`GrpHdr/CreDtTm`) |
| `ISO-HDR-003` | ERROR | `NbOfTxs` positive integer matching `CdtTrfTxInf` leg count (header and per-`PmtInf` in `pain.001`) | ISO 20022 `Max15NumericText` (`NbOfTxs`) |
| `ISO-HDR-004` | ERROR | `CtrlSum` equals exact decimal sum of leg amounts (skipped when amounts are unparseable or mixed-currency) | ISO 20022 `DecimalNumber` (`CtrlSum`) |
| `ISO-IBAN-001` | ERROR | IBAN format, country length, and mod-97 check digits | ISO 13616-1 / ISO 13616-2 (IBAN) |
| `ISO-BIC-001` | ERROR | `BICFI`/`BIC` 8 or 11 chars with valid ISO 3166 country code | ISO 9362 (BIC) |
| `ISO-LEI-001` | ERROR | `LEI` 20 chars with ISO 7064 mod-97-10 check digits | ISO 17442 / ISO 7064 Mod 97-10 (LEI) |
| `ISO-CCY-001` | ERROR | Every `Ccy` attribute is a valid ISO 4217 currency code | ISO 4217 (Currency Codes) |
| `ISO-CCY-002` | ERROR | Amount fractional digits do not exceed currency minor-unit exponent | ISO 4217 (Minor Unit Exponent) |
| `ISO-AMT-001` | ERROR | Amounts are plain decimals strictly greater than zero (no scientific notation, sign, or commas) | ISO 20022 `ActiveOrHistoricCurrencyAndAmount` / `DecimalNumber` |
| `ISO-UETR-001` | ERROR | `UETR` is a lowercase canonical UUIDv4 string | RFC 9562 / ISO 20022 `UUIDv4Identifier` (`UETR`) |
| `ISO-DT-001` | ERROR | `IntrBkSttlmDt` and `ReqdExctnDt/Dt` are strict calendar `YYYY-MM-DD` dates | ISO 8601 / ISO 20022 `ISODate` |
| `ISO-TX-001` | ERROR | `EndToEndId` present per leg; `EndToEndId`, `InstrId`, and `TxId` non-blank and 1..35 chars | ISO 20022 `Max35Text` (`EndToEndId`, `InstrId`, `TxId`) |
| `ISO-CCY-003` | WARNING | `CtrlSum` spans transaction amounts with multiple distinct currencies | ISO 20022 Control Sum Semantics (`CtrlSum`) |

These rules are not CBPR+, SEPA, FedNow, or scheme-specific rulebooks. They do not validate commercial usage guidelines, bilateral bank rules, BIC directory membership, or sanctions/compliance screening.

## XSD sourcing

No raw official `iso20022.org` XSD files are committed in this repository. Offline unit tests use a minimal hand-written synthetic schema at `iso20022-core/src/test/resources/schemas/synthetic-pacs.008.001.08.xsd`. For real schema checks, supply downloaded schemas via `--xsd-dir` and pin them with `--xsd-manifest`. See [docs/xsd-sourcing.md](docs/xsd-sourcing.md).

## Known v1 limits

- Zero Spring Boot, Kafka, Postgres, Flyway, Testcontainers, or Docker coverage.
- `ValidateCommand` parses the input XML file twice when `--xsd-dir` is enabled (once directly, once inside `XsdValidator`).
- `PiiRedactor.redactXmlText` does not match `<![CDATA[...]]>` inside sensitive tags or mask non-IBAN raw values quoted inside plain-text XSD `SAXParseException` messages (the 15 public rules keep raw values out of `message`).
- Planned v2 options: seeded negative-fixture mutator, StAX streaming mode for large `camt.053` statements, and an optional `prowide-iso20022` bridge.

## License

MIT
