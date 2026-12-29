# XSD Sourcing and Specification References

Verification date: 2026-12-29.

## Decision

No raw official `iso20022.org` XSD files are committed in this repository.
`iso20022-kit` is licensed under the MIT License (`LICENSE`). Official ISO 20022
schemas remain outside Git and are supplied by users at runtime.

## Why Official XSDs Are Not Committed

Based on web search results for `iso20022.org` (direct `curl` requests to
`iso20022.org` returned HTTP 403 on 2026-12-29, so review the live pages in a
browser before redistributing raw schemas):

- **ISO 20022 Terms of Use** (`https://www.iso20022.org/terms-use`): materials
  are intended to be used and reproduced freely under the ISO 20022 Intellectual
  Property Right Policy, provided replications state they are not the official
  site and that `https://www.iso20022.org` is the sole source of up-to-date
  materials. Materials are provided "as is" without warranties, and ISO and the
  Registration Authority (SWIFT) disclaim liability.
- **ISO 20022 IPR Policy** (on `https://www.iso20022.org`): contributing
  organizations retain their underlying intellectual property rights on content
  submitted to the Financial Repository and grant third parties a non-exclusive,
  royalty-free license to use the published information.

Because the MIT License grants broad redistribution and sublicensing rights
without those source-attribution, non-official-site, and "as is" conditions or
contributor-specific IPR notices, raw `iso20022.org` XSDs are not placed under
this repository's MIT License. Keeping schemas external also avoids drifting
from current Registration Authority releases.

### How Comparable Open-Source Projects Handle This

Checked via GitHub API on 2026-12-29:

- **`prowide/prowide-iso20022`** (`https://github.com/prowide/prowide-iso20022`,
  `Apache-2.0`, active): licenses its Java framework and generated model modules
  (`model-pacs-mx`, `model-pain-mx`, etc.) under Apache-2.0; there is no
  top-level `xsd/` directory (`model-pacs-mx/src/main/resources` returned 404).
- **`moov-io/iso20022`** (`https://github.com/moov-io/iso20022`, `Apache-2.0`,
  archived): licenses its Go code and config files under Apache-2.0; there is no
  top-level `xsd/` directory.
- **`moov-io/fedwire20022`** (`https://github.com/moov-io/fedwire20022`,
  `Apache-2.0`, active): one of Moov's rail-specific successors; it does store
  raw XSD files under `xsd/iso/` (including `pacs.008.001.08.xsd`) to generate
  Go types with `moov-io/xsd2go`. Its Apache-2.0 license governs the repository
  code and does not replace checking ISO 20022 Registration Authority terms for
  raw schema files.

## How Users Supply Official Schemas

Download the required message set XSDs directly from `https://www.iso20022.org`
(Message Definitions Catalogue or Message Archive) into a local directory, then
pass `--xsd-dir` and optionally `--xsd-manifest`:

```bash
java -jar iso20022-cli/target/iso20022-cli.jar validate \
  --xsd-dir /path/to/schemas \
  --xsd-manifest /path/to/schemas.sha256 \
  payment.xml
```

- `--xsd-dir <dir>`: directory containing `*.xsd` files. `XsdValidator` parses
  each schema's `targetNamespace` with `HardenedXmlParser` and selects the file
  matching the XML document's root namespace (or `MessageType.namespacePrefix()`).
  Input XML is parsed through `HardenedXmlParser` first so DOCTYPE/XXE and
  entity-expansion payloads are rejected before schema validation runs.
- `--xsd-manifest <sha256-file>`: optional SHA-256 pin file. Both formats are
  accepted (blank lines and `#` comments are ignored; hex digests are normalized
  to lowercase):
  - `<sha256>  <filename>` (`sha256sum` output format)
  - `<filename>=<sha256>`
  When a manifest is supplied, validation fails if the matched schema filename
  is missing from the manifest or its SHA-256 digest does not match.

### Offline Caching in CI

1. Download the required XSDs once from `iso20022.org` and compute their
   checksums (for example `sha256sum *.xsd > schemas.sha256`).
2. Commit only the checksum manifest (`schemas.sha256`) in your own CI
   configuration—not the raw XSD files.
3. Populate your CI cache or private artifact store with the XSD archive keyed
   by the manifest hash so builds run offline and never fetch schemas from the
   internet at test time.
4. Note `.gitignore` ignores `*.xsd-cache/` to prevent accidental commits of
   local schema caches.

## Offline Unit Tests

The test suite runs fully offline without official XSDs. It uses a minimal,
hand-written synthetic schema at:

- `iso20022-core/src/test/resources/schemas/synthetic-pacs.008.001.08.xsd`

The file header marks it as a synthetic test fixture not copied from or derived
from `iso20022.org`. It exercises valid XML, schema violations, SHA-256 pin
verification, and SHA-256 pin mismatch handling.

## Supported Message Families and Observed Versions

Namespace URNs follow `urn:iso:std:iso:20022:tech:xsd:<msg>.001.<version>`.
`MessageType` matches by namespace prefix so newer or archived versions work
without code changes.

| Family | Message | Namespace prefix | Versions observed on `iso20022.org` (2026-12-29) |
| --- | --- | --- | --- |
| `pacs.008` | FI to FI Customer Credit Transfer | `urn:iso:std:iso:20022:tech:xsd:pacs.008.` | `.08`, `.10`, `.11`, `.12`, `.13`, `.14` |
| `pacs.009` | Financial Institution Credit Transfer | `urn:iso:std:iso:20022:tech:xsd:pacs.009.` | `.08`, `.09`, `.10`, `.11`, `.12`, `.13` |
| `pain.001` | Customer Credit Transfer Initiation | `urn:iso:std:iso:20022:tech:xsd:pain.001.` | `.09`, `.10`, `.11`, `.12`, `.13`, `.14` |

Active versus archived status shifts with ISO 20022 maintenance releases; check
the Message Definitions Catalogue and Message Archive on
`https://www.iso20022.org` for the exact version required by your payment rail.

## Public Standard Citations

The built-in invariant rules reference only public specifications:

| Domain | Standard | Reference |
| --- | --- | --- |
| IBAN format & country length | ISO 13616-1:2020 (*Part 1: Structure of the IBAN*) | `https://www.iso.org` (ISO catalogue lookup; direct `curl` returned 403) |
| BIC format (8 or 11 chars) | ISO 9362:2022 (*Business identifier code (BIC)*) | `https://www.iso.org` (Registration Authority: SWIFT) |
| LEI format (20 chars) | ISO 17442-1:2020 (*Part 1: Assignment*) | `https://www.iso.org` |
| Mod-97-10 check digits (IBAN, LEI) | ISO/IEC 7064:2003 (*Check character systems*) | `https://www.iso.org` |
| Currency codes & minor units | ISO 4217:2015 (*Codes for the representation of currencies*) | SIX Group Maintenance Agency List One XML: `https://www.six-group.com/dam/download/financial-information/data-center/iso-currrency/lists/list-one.xml` (HTTP 200 on 2026-12-29; `Pblshd="2026-09-17"`) |
| UUIDv4 (`UETR`) | RFC 9562 (*Universally Unique IDentifiers*, May 2024; obsoletes RFC 4122) | `https://datatracker.ietf.org/doc/rfc9562/` (HTTP 200), `https://www.rfc-editor.org/rfc/rfc9562.txt` (HTTP 200) |
| Calendar date & date-time | ISO 8601-1:2019 (*Part 1: Basic rules*) | `https://www.iso.org` |

Note: the triple-`r` segment `iso-currrency` in the SIX Group URL is part of
the live published path verified on 2026-12-29.
