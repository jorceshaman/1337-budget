"""Shared pure-stdlib helpers for the 59-language pre-APK i18n queue."""

from __future__ import annotations

from collections import Counter
import hashlib
import json
import os
from pathlib import Path
import re
import unicodedata
import xml.etree.ElementTree as ET

# Base English lives in `values/`; these 60 resource folders cover all 59 ML Kit
# target language codes (Chinese split into zh-rCN / zh-rTW; Tagalog mirrored to b+fil).
TARGET_LOCALES: tuple[tuple[str, str], ...] = (
    ("values-af", "af"),
    ("values-ar", "ar"),
    ("values-be", "be"),
    ("values-bg", "bg"),
    ("values-bn", "bn"),
    ("values-ca", "ca"),
    ("values-cs", "cs"),
    ("values-cy", "cy"),
    ("values-da", "da"),
    ("values-de", "de"),
    ("values-el", "el"),
    ("values-eo", "eo"),
    ("values-es", "es"),
    ("values-et", "et"),
    ("values-fa", "fa"),
    ("values-fi", "fi"),
    ("values-fr", "fr"),
    ("values-ga", "ga"),
    ("values-gl", "gl"),
    ("values-gu", "gu"),
    ("values-hi", "hi"),
    ("values-hr", "hr"),
    ("values-ht", "ht"),
    ("values-hu", "hu"),
    ("values-in", "id"),
    ("values-is", "is"),
    ("values-it", "it"),
    ("values-iw", "he"),
    ("values-ja", "ja"),
    ("values-ka", "ka"),
    ("values-kn", "kn"),
    ("values-ko", "ko"),
    ("values-lt", "lt"),
    ("values-lv", "lv"),
    ("values-mk", "mk"),
    ("values-mr", "mr"),
    ("values-ms", "ms"),
    ("values-mt", "mt"),
    ("values-nb", "no"),
    ("values-nl", "nl"),
    ("values-pl", "pl"),
    ("values-pt", "pt"),
    ("values-ro", "ro"),
    ("values-ru", "ru"),
    ("values-sk", "sk"),
    ("values-sl", "sl"),
    ("values-sq", "sq"),
    ("values-sv", "sv"),
    ("values-sw", "sw"),
    ("values-ta", "ta"),
    ("values-te", "te"),
    ("values-th", "th"),
    ("values-tl", "tl"),
    ("values-b+fil", "tl"),
    ("values-tr", "tr"),
    ("values-uk", "uk"),
    ("values-ur", "ur"),
    ("values-vi", "vi"),
    ("values-zh-rCN", "zh-CN"),
    ("values-zh-rTW", "zh-TW"),
)

REP_INTS: dict[str, int] = {
    "zero": 0,
    "one": 1,
    "two": 2,
    "few": 3,
    "many": 11,
    "other": 100,
}

# Matches Android Lint CLDR42Database (targetSdk = 37) cardinal plural quantities.
CLDR_QUANTITIES: dict[str, tuple[str, ...]] = {
    "values-in": ("other",),
    "values-ja": ("other",),
    "values-ko": ("other",),
    "values-ms": ("other",),
    "values-th": ("other",),
    "values-vi": ("other",),
    "values-zh-rCN": ("other",),
    "values-zh-rTW": ("other",),
    "values-ar": ("zero", "one", "two", "few", "many", "other"),
    "values-cy": ("zero", "one", "two", "few", "many", "other"),
    "values-ga": ("one", "two", "few", "many", "other"),
    "values-mt": ("one", "two", "few", "many", "other"),
    "values-be": ("one", "few", "many", "other"),
    "values-cs": ("one", "few", "many", "other"),
    "values-lt": ("one", "few", "many", "other"),
    "values-pl": ("one", "few", "many", "other"),
    "values-ru": ("one", "few", "many", "other"),
    "values-sk": ("one", "few", "many", "other"),
    "values-uk": ("one", "few", "many", "other"),
    "values-lv": ("zero", "one", "other"),
    "values-sl": ("one", "two", "few", "other"),
    "values-iw": ("one", "two", "other"),
    "values-hr": ("one", "few", "other"),
    "values-ro": ("one", "few", "other"),
    "values-ca": ("one", "many", "other"),
    "values-es": ("one", "many", "other"),
    "values-fr": ("one", "many", "other"),
    "values-it": ("one", "many", "other"),
    "values-pt": ("one", "many", "other"),
}

DEFAULT_QUANTITIES: tuple[str, ...] = ("one", "other")

QUANTITY_ORDER: dict[str, int] = {
    "zero": 0,
    "one": 1,
    "two": 2,
    "few": 3,
    "many": 4,
    "other": 5,
}

POSITIONAL_SPEC_RE = re.compile(
    r"%\d+\$[-#+0,(]*(?:\d+)?(?:\.\d+)?[bcdeEfgGhHosSxX]"
)
POSITIONAL_INT_SPEC_RE = re.compile(r"%\d+\$[-#+0,(]*(?:\d+)?d")
TOKEN_OR_PERCENT_RE = re.compile(
    r"%%|%\d+\$[-#+0,(]*(?:\d+)?(?:\.\d+)?[bcdeEfgGhHosSxX]"
)
STRAY_PERCENT_RE = re.compile(
    r"%%|%\d+\$[-#+0,(]*(?:\d+)?(?:\.\d+)?[bcdeEfgGhHosSxX]|%"
)
UNESCAPE_RE = re.compile(r"\\(.)", re.DOTALL)
TOKEN_RESTORE_RE = re.compile(
    r"[\u27e6\[\u3010\u301a]?\s*X1337T(\d+)\s*[\u27e7\]\u3011\u301b]?",
    re.IGNORECASE,
)
NL_RESTORE_RE = re.compile(
    r"[\u27e6\[\u3010\u301a]?\s*X1337NL\s*[\u27e7\]\u3011\u301b]?",
    re.IGNORECASE,
)
ALT_TOKEN_RESTORE_RE = re.compile(r"\[\[\s*T(\d+)\s*\]\]", re.IGNORECASE)
ALT_NL_RESTORE_RE = re.compile(r"\[\[\s*NL\s*\]\]", re.IGNORECASE)
RAW_AMP_RE = re.compile(r"&(?!amp;|lt;|gt;|quot;|apos;|#\d+;|#x[0-9a-fA-F]+;)")
UNESCAPED_APOS_RE = re.compile(r"(?<!\\)'")
ASCII_LETTER_RE = re.compile(r"[A-Za-z]")
LITERAL_INT_RE = re.compile(r"(?<![A-Za-z0-9_])\d+(?![A-Za-z0-9_])")
ILLEGAL_XML_RE = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f\ud800-\udfff]")

EXPLICIT_GLOSSARY_TERMS: tuple[str, ...] = (
    # App & project brand names
    "1337 Budgeting",
    "1337Budget",
    "1337 Budget",
    "jorceshaman",
    "GNU GPLv3",
    "GPL-3.0",
    "GPLv3",
    # Third-party services & platforms referenced in UI
    "beta-bridge.simplefin.org",
    "SimpleFIN Bridge",
    "SimpleFIN",
    "Android Keystore",
    "Google Sheets",
    "Android",
    "GitHub",
    "Excel",
    # File formats, storage, crypto & technical acronyms
    "AES-256-GCM",
    "AES-256",
    "SQLite WAL",
    "SQLite",
    "OLED",
    "HTTPS",
    "HTTP",
    "YYYY-MM-DD",
    ".xlsx",
    ".csv",
    ".bak",
    "XLSX",
    "CSV",
    "TSV",
    "OFX",
    "QFX",
    "QIF",
    "JSON",
    "PDF",
    "API",
    "URL",
    "PIN",
    "WAL",
    # Finance & tax-advantaged account acronyms
    "401(k)",
    "HYSA",
    "APR",
    "APY",
    "ACH",
    "IRA",
    "HSA",
    "FSA",
    "CD",
    # ISO 4217 currency codes
    "USD",
    "EUR",
    "GBP",
    "CAD",
    "AUD",
    "NZD",
    "CHF",
    "JPY",
    "CNY",
    "HKD",
    "SGD",
    "INR",
    "MXN",
    "BRL",
    "KRW",
    "SEK",
    "NOK",
    "DKK",
    "PLN",
    "ZAR",
)

UNESCAPE_MAP: dict[str, str] = {
    "n": "\n",
    "t": "\t",
    "'": "'",
    '"': '"',
    "\\": "\\",
    "@": "@",
    "?": "?",
}


def repo_root() -> Path:
    return Path(__file__).resolve().parents[2]


def default_res_dir() -> Path:
    return repo_root() / "app" / "src" / "main" / "res"


def default_lock_file() -> Path:
    return Path(__file__).resolve().parent / "master_strings_lock.json"


def default_pending_file() -> Path:
    return Path(__file__).resolve().parent / "pending_translations.json"


def default_cache_file() -> Path:
    return Path(__file__).resolve().parent / ".translation_cache.sqlite"


def get_cldr_quantities(folder_name: str) -> tuple[str, ...]:
    return CLDR_QUANTITIES.get(folder_name, DEFAULT_QUANTITIES)


def list_base_string_files(values_dir: Path) -> list[Path]:
    return sorted(
        p for p in values_dir.glob("strings*.xml") if p.is_file()
    )


def compute_source_files_sha256(values_dir: Path) -> dict[str, str]:
    digests: dict[str, str] = {}
    for path in list_base_string_files(values_dir):
        digests[path.name] = hashlib.sha256(path.read_bytes()).hexdigest()
    return digests


def unescape_android_xml_text(raw: str) -> tuple[str, bool]:
    """Decode Android XML string syntax to logical plain text."""
    preserve_quotes = False
    text = raw
    if len(text) >= 2 and text.startswith('"') and text.endswith('"'):
        preserve_quotes = True
        text = text[1:-1]
    elif text != text.strip(" \t\r\n"):
        text = text.strip(" \t\r\n")
    text = UNESCAPE_RE.sub(lambda m: UNESCAPE_MAP.get(m.group(1), m.group(0)), text)
    return text, preserve_quotes


def _escape_stray_percent(text: str) -> str:
    return STRAY_PERCENT_RE.sub(lambda m: "%%" if m.group(0) == "%" else m.group(0), text)


def _xml_escape_text(text: str) -> str:
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def _xml_escape_attr(text: str) -> str:
    return _xml_escape_text(text).replace('"', "&quot;")


def serialize_android_xml_text(
    logical_text: str,
    preserve_quotes: bool,
    had_positional_specs: bool,
) -> tuple[str, bool]:
    """Encode logical plain text into Android aapt2-safe XML content.

    Returns (xml_escaped_content, needs_formatted_false).
    """
    cleaned = ILLEGAL_XML_RE.sub("", logical_text.replace("\r\n", "\n").replace("\r", "\n"))
    if had_positional_specs:
        cleaned = _escape_stray_percent(cleaned)
    needs_formatted_false = (not had_positional_specs) and ("%" in cleaned)

    out = (
        cleaned.replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace('"', '\\"')
        .replace("\n", "\\n")
        .replace("\t", "\\t")
    )
    if preserve_quotes or out.startswith(" ") or out.endswith(" "):
        out = f'"{out}"'
    elif out.startswith("@") or out.startswith("?"):
        out = "\\" + out
    return _xml_escape_text(out), needs_formatted_false


def entry_sha256(entry: dict) -> str:
    payload = json.dumps(
        {
            "type": entry["type"],
            "file": entry["file"],
            "value": entry.get("value"),
            "quantities": entry.get("quantities"),
            "preserve_quotes": entry.get("preserve_quotes", False),
            "preserve_quotes_by_qty": entry.get("preserve_quotes_by_qty"),
        },
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
    )
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def parse_base_resources(values_dir: Path) -> tuple[dict[str, dict], tuple[str, ...]]:
    """Parse translatable <string> and <plurals> plus non-translatable glossary terms."""
    entries: dict[str, dict] = {}
    glossary: set[str] = set(EXPLICIT_GLOSSARY_TERMS)

    for xml_path in list_base_string_files(values_dir):
        tree = ET.parse(xml_path)
        root = tree.getroot()
        for child in root:
            name = child.attrib.get("name", "").strip()
            if not name:
                continue
            translatable = child.attrib.get("translatable", "true").lower() != "false"
            if child.tag == "string":
                raw = child.text or ""
                logical, preserve_quotes = unescape_android_xml_text(raw)
                if not translatable:
                    if (
                        len(logical) >= 3
                        and name.startswith(("brand_", "app_name"))
                        and "%" not in logical
                    ):
                        glossary.add(logical)
                    continue
                entry_id = f"string:{name}"
                entry = {
                    "id": entry_id,
                    "type": "string",
                    "name": name,
                    "file": xml_path.name,
                    "value": logical,
                    "preserve_quotes": preserve_quotes,
                }
                entry["sha256"] = entry_sha256(entry)
                entries[entry_id] = entry
            elif child.tag == "plurals":
                if not translatable:
                    continue
                quantities: dict[str, str] = {}
                preserve_by_qty: dict[str, bool] = {}
                for item in child.findall("item"):
                    qty = item.attrib.get("quantity", "").strip()
                    if not qty:
                        continue
                    logical, pq = unescape_android_xml_text(item.text or "")
                    quantities[qty] = logical
                    if pq:
                        preserve_by_qty[qty] = True
                if not quantities:
                    continue
                entry_id = f"plurals:{name}"
                entry = {
                    "id": entry_id,
                    "type": "plurals",
                    "name": name,
                    "file": xml_path.name,
                    "quantities": quantities,
                    "preserve_quotes_by_qty": preserve_by_qty,
                }
                entry["sha256"] = entry_sha256(entry)
                entries[entry_id] = entry

    sorted_glossary = tuple(sorted(glossary, key=lambda t: (-len(t), t)))
    return entries, sorted_glossary


def build_glossary_regex(glossary: tuple[str, ...]) -> re.Pattern[str] | None:
    if not glossary:
        return None
    escaped = "|".join(re.escape(term) for term in glossary)
    return re.compile(rf"(?<![A-Za-z0-9])(?:{escaped})(?![A-Za-z0-9])")


def shield_text(
    text: str,
    glossary_re: re.Pattern[str] | None = None,
    alt_style: bool = False,
    shield_int_literals: bool = False,
) -> tuple[str, list[str]]:
    """Replace format specifiers, %%, newlines, and glossary terms with immutable tokens."""
    tokens: list[str] = []

    def stash(value: str) -> str:
        idx = len(tokens)
        tokens.append(value)
        return f"[[T{idx}]]" if alt_style else f"\u27e6X1337T{idx}\u27e7"

    nl_marker = "[[NL]]" if alt_style else "\u27e6X1337NL\u27e7"
    out = TOKEN_OR_PERCENT_RE.sub(lambda m: stash(m.group(0)), text)
    out = out.replace("\n", nl_marker)
    if glossary_re is not None:
        out = glossary_re.sub(lambda m: stash(m.group(0)), out)
    if shield_int_literals:
        # Guard pre-existing integers (e.g. "50", "2") after shielding X1337T tokens.
        out = _shield_numbers_outside_tokens(out, stash)
    return out, tokens


def _shield_numbers_outside_tokens(text: str, stash) -> str:
    token_pat = re.compile(r"\u27e6X1337(?:T\d+|NL)\u27e7|\[\[(?:T\d+|NL)\]\]")
    parts: list[str] = []
    pos = 0
    for match in token_pat.finditer(text):
        parts.append(LITERAL_INT_RE.sub(lambda m: stash(m.group(0)), text[pos : match.start()]))
        parts.append(match.group(0))
        pos = match.end()
    parts.append(LITERAL_INT_RE.sub(lambda m: stash(m.group(0)), text[pos:]))
    return "".join(parts)


def unshield_text(text: str, tokens: list[str], alt_style: bool = False) -> str:
    """Restore shielded format specifiers, glossary terms, and newlines."""
    token_re = ALT_TOKEN_RESTORE_RE if alt_style else TOKEN_RESTORE_RE
    nl_re = ALT_NL_RESTORE_RE if alt_style else NL_RESTORE_RE

    def restore(match: re.Match[str]) -> str:
        idx = int(match.group(1))
        if 0 <= idx < len(tokens):
            return tokens[idx]
        return match.group(0)

    out = token_re.sub(restore, text)
    out = nl_re.sub("\n", out)
    return out


def has_translatable_letters(shielded: str) -> bool:
    stripped = re.sub(r"\u27e6X1337(?:T\d+|NL)\u27e7|\[\[(?:T\d+|NL)\]\]", "", shielded)
    return bool(ASCII_LETTER_RE.search(stripped))


def text_sha256(shielded_text: str) -> str:
    return hashlib.sha256(shielded_text.encode("utf-8")).hexdigest()


def verify_placeholder_parity(source_logical: str, translated_logical: str) -> bool:
    return Counter(POSITIONAL_SPEC_RE.findall(source_logical)) == Counter(
        POSITIONAL_SPEC_RE.findall(translated_logical)
    )


def select_plural_quantity_spec(en_quantities: dict[str, str]) -> str | None:
    """Pick the %N$d specifier governing singular/plural inflection."""
    sample = en_quantities.get("other") or en_quantities.get("one") or ""
    specs = list(POSITIONAL_INT_SPEC_RE.finditer(sample))
    if not specs:
        return None
    if len(specs) == 1:
        return specs[0].group(0)
    one_text = en_quantities.get("one", "")
    other_text = en_quantities.get("other", "")
    if one_text and other_text:
        diff_idx = 0
        limit = min(len(one_text), len(other_text))
        while diff_idx < limit and one_text[diff_idx] == other_text[diff_idx]:
            diff_idx += 1
        before = [m for m in POSITIONAL_INT_SPEC_RE.finditer(other_text) if m.start() <= diff_idx]
        if before:
            return before[-1].group(0)
    return specs[0].group(0)


def prepare_plural_probe(
    en_quantities: dict[str, str],
    quantity: str,
    glossary_re: re.Pattern[str] | None,
) -> tuple[str, list[str], str | None, int, str]:
    """Build a representative-integer probe string for CLDR plural inflection.

    Returns (shielded_probe, tokens, target_spec, rep_int, source_template).
    """
    if quantity == "one" and "one" in en_quantities:
        template = en_quantities["one"]
    else:
        template = en_quantities.get("other") or next(iter(en_quantities.values()))

    target_spec = select_plural_quantity_spec(en_quantities)
    rep_int = REP_INTS.get(quantity, 100)
    if target_spec is None or target_spec not in template:
        shielded, tokens = shield_text(template, glossary_re=glossary_re)
        return shielded, tokens, None, rep_int, template

    sentinel = "\u27e6X1337NUM\u27e7"
    marked = template.replace(target_spec, sentinel, 1)
    shielded, tokens = shield_text(
        marked,
        glossary_re=glossary_re,
        shield_int_literals=True,
    )
    shielded = shielded.replace(sentinel, str(rep_int), 1)
    return shielded, tokens, target_spec, rep_int, template


def _to_ascii_digit(ch: str) -> str | None:
    try:
        return str(unicodedata.digit(ch))
    except (TypeError, ValueError):
        return None


def restore_plural_probe(
    translated_probe: str,
    tokens: list[str],
    target_spec: str | None,
    rep_int: int,
) -> str | None:
    """Restore representative integer (including localized digits) back to %N$d.

    Returns None when the translated text spelled out the number as words instead of digits.
    """
    if target_spec is None:
        return unshield_text(translated_probe, tokens)

    target_digits = str(rep_int)
    # Search outside shielded token markers so we never match digits inside X1337T0.
    marker_pat = re.compile(r"\u27e6X1337(?:T\d+|NL)\u27e7")
    search_idx = 0
    for marker in list(marker_pat.finditer(translated_probe)) + [None]:
        end_idx = marker.start() if marker is not None else len(translated_probe)
        segment = translated_probe[search_idx:end_idx]
        found = _find_digit_run(segment, target_digits)
        if found is not None:
            start, stop = found
            replaced = (
                translated_probe[: search_idx + start]
                + target_spec
                + translated_probe[search_idx + stop :]
            )
            return unshield_text(replaced, tokens)
        if marker is not None:
            search_idx = marker.end()
    return None


def _find_digit_run(segment: str, target_digits: str) -> tuple[int, int] | None:
    i = 0
    n = len(segment)
    while i < n:
        d = _to_ascii_digit(segment[i])
        if d is None:
            i += 1
            continue
        start = i
        chars = [d]
        i += 1
        while i < n:
            nxt = _to_ascii_digit(segment[i])
            if nxt is None:
                break
            chars.append(nxt)
            i += 1
        if "".join(chars) == target_digits:
            return start, i
    return None


def render_locale_xml(
    file_entries: list[dict],
    translations: dict[str, dict],
    folder_name: str,
) -> str:
    """Serialize translated <string> and <plurals> entries for one Android resource file."""
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    quantities_needed = get_cldr_quantities(folder_name)

    for entry in file_entries:
        entry_id = entry["id"]
        name_attr = _xml_escape_attr(entry["name"])
        if entry["type"] == "string":
            src = entry["value"]
            translated = translations.get(entry_id, {}).get("value", src)
            had_specs = bool(POSITIONAL_SPEC_RE.search(src))
            xml_val, needs_unformatted = serialize_android_xml_text(
                translated,
                preserve_quotes=entry.get("preserve_quotes", False),
                had_positional_specs=had_specs,
            )
            fmt_attr = ' formatted="false"' if needs_unformatted else ""
            lines.append(f'    <string name="{name_attr}"{fmt_attr}>{xml_val}</string>')
        elif entry["type"] == "plurals":
            en_q = entry["quantities"]
            pq_map = entry.get("preserve_quotes_by_qty") or {}
            tr_q = translations.get(entry_id, {}).get("quantities", {})
            lines.append(f'    <plurals name="{name_attr}">')
            for qty in sorted(quantities_needed, key=lambda q: QUANTITY_ORDER.get(q, 99)):
                fallback_src = en_q["one"] if (qty == "one" and "one" in en_q) else en_q.get("other", "")
                val = tr_q.get(qty, fallback_src)
                had_specs = bool(POSITIONAL_SPEC_RE.search(fallback_src))
                xml_val, _ = serialize_android_xml_text(
                    val,
                    preserve_quotes=bool(pq_map.get(qty, False)),
                    had_positional_specs=had_specs,
                )
                lines.append(f'        <item quantity="{qty}">{xml_val}</item>')
            lines.append("    </plurals>")

    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def validate_locale_xml(
    xml_text: str,
    file_entries: list[dict],
    folder_name: str,
) -> list[str]:
    """Validate XML well-formedness, escaping, CLDR quantities, and placeholder parity."""
    errors: list[str] = []
    if RAW_AMP_RE.search(xml_text):
        errors.append(f"{folder_name}: contains unescaped '&' entity")
    try:
        root = ET.fromstring(xml_text)
    except ET.ParseError as exc:
        errors.append(f"{folder_name}: XML parse error: {exc}")
        return errors

    quantities_expected = set(get_cldr_quantities(folder_name))
    expected_by_id = {e["id"]: e for e in file_entries}

    seen_ids: set[str] = set()
    for elem in root:
        name = elem.attrib.get("name", "")
        if elem.tag == "string":
            entry_id = f"string:{name}"
            seen_ids.add(entry_id)
            src_entry = expected_by_id.get(entry_id)
            if src_entry is None:
                errors.append(f"{folder_name}: unexpected string '{name}'")
                continue
            raw = elem.text or ""
            if UNESCAPED_APOS_RE.search(raw.replace("\\\\", "")):
                errors.append(f"{folder_name}: unescaped apostrophe in string '{name}'")
            logical, _ = unescape_android_xml_text(raw)
            if not verify_placeholder_parity(src_entry["value"], logical):
                errors.append(
                    f"{folder_name}: placeholder mismatch in string '{name}'"
                )
        elif elem.tag == "plurals":
            entry_id = f"plurals:{name}"
            seen_ids.add(entry_id)
            src_entry = expected_by_id.get(entry_id)
            if src_entry is None:
                errors.append(f"{folder_name}: unexpected plurals '{name}'")
                continue
            en_q = src_entry["quantities"]
            seen_q: set[str] = set()
            for item in elem.findall("item"):
                qty = item.attrib.get("quantity", "")
                seen_q.add(qty)
                raw = item.text or ""
                if UNESCAPED_APOS_RE.search(raw.replace("\\\\", "")):
                    errors.append(f"{folder_name}: unescaped apostrophe in plurals '{name}'[{qty}]")
                logical, _ = unescape_android_xml_text(raw)
                src_ref = en_q["one"] if (qty == "one" and "one" in en_q) else en_q.get("other", "")
                if not verify_placeholder_parity(src_ref, logical):
                    errors.append(
                        f"{folder_name}: placeholder mismatch in plurals '{name}'[{qty}]"
                    )
            if seen_q != quantities_expected:
                errors.append(
                    f"{folder_name}: plural quantities mismatch for '{name}': got {sorted(seen_q)} expected {sorted(quantities_expected)}"
                )

    missing = set(expected_by_id.keys()) - seen_ids
    if missing:
        errors.append(f"{folder_name}: missing {len(missing)} entries (e.g. {sorted(missing)[0]})")
    return errors


def atomic_write_text(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(content, encoding="utf-8", newline="\n")
    os.replace(tmp, path)


def read_json(path: Path) -> dict:
    if not path.is_file():
        return {}
    raw = path.read_text(encoding="utf-8").strip()
    if not raw:
        return {}
    data = json.loads(raw)
    return data if isinstance(data, dict) else {}


def write_json(path: Path, payload: dict) -> None:
    atomic_write_text(
        path,
        json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
    )
