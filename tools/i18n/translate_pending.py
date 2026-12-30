"""Pure-stdlib 59-language pre-APK translator draining pending_translations.json."""

from __future__ import annotations

import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
import http.client
import json
import os
from pathlib import Path
import random
import re
import sqlite3
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from i18n_common import (  # noqa: E402
    POSITIONAL_SPEC_RE,
    TARGET_LOCALES,
    atomic_write_text,
    build_glossary_regex,
    compute_source_files_sha256,
    default_cache_file,
    default_lock_file,
    default_pending_file,
    default_res_dir,
    get_cldr_quantities,
    has_translatable_letters,
    parse_base_resources,
    prepare_plural_probe,
    read_json,
    render_locale_xml,
    restore_plural_probe,
    shield_text,
    text_sha256,
    unescape_android_xml_text,
    unshield_text,
    validate_locale_xml,
    verify_placeholder_parity,
    write_json,
)
from stage_string_changes import stage_changes  # noqa: E402

MARKER_PREFIX_RE = re.compile(
    r"[\u27e6\[\u3010\u301a]?\s*X1337I(\d+)\s*[\u27e7\]\u3011\u301b]?\s*",
    re.IGNORECASE,
)


class _NoRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise urllib.error.HTTPError(req.full_url, code, msg, headers, fp)


_NO_REDIRECT_OPENER = urllib.request.build_opener(_NoRedirectHandler())


class TranslationCache:
    """Thread-safe SQLite (sha256, locale) cache."""

    def __init__(self, cache_path: Path) -> None:
        cache_path.parent.mkdir(parents=True, exist_ok=True)
        self._conn = sqlite3.connect(str(cache_path), check_same_thread=False)
        self._lock = threading.Lock()
        with self._lock:
            self._conn.execute("PRAGMA journal_mode=WAL")
            self._conn.execute(
                """
                CREATE TABLE IF NOT EXISTS translations (
                    sha256 TEXT NOT NULL,
                    locale TEXT NOT NULL,
                    translated TEXT NOT NULL,
                    PRIMARY KEY (sha256, locale)
                )
                """
            )
            self._conn.commit()

    def load_for_locale(self, api_lang: str, hashes: set[str]) -> dict[str, str]:
        if not hashes:
            return {}
        found: dict[str, str] = {}
        hash_list = list(hashes)
        with self._lock:
            for i in range(0, len(hash_list), 800):
                chunk = hash_list[i : i + 800]
                placeholders = ",".join("?" for _ in chunk)
                rows = self._conn.execute(
                    f"SELECT sha256, translated FROM translations WHERE locale = ? AND sha256 IN ({placeholders})",
                    [api_lang, *chunk],
                ).fetchall()
                for digest, text in rows:
                    found[digest] = text
        return found

    def put_many(self, api_lang: str, pairs: list[tuple[str, str]]) -> None:
        if not pairs:
            return
        with self._lock:
            self._conn.executemany(
                "INSERT OR REPLACE INTO translations (sha256, locale, translated) VALUES (?, ?, ?)",
                [(digest, api_lang, translated) for digest, translated in pairs],
            )
            self._conn.commit()

    def close(self) -> None:
        with self._lock:
            self._conn.close()


class HttpTranslator:
    """Zero-dependency HTTPS translator supporting gtx, Cloud Translate v2, and Gemini API."""

    def __init__(
        self,
        endpoint_url: str | None = None,
        pacing_sec: float | None = None,
        max_retries: int = 4,
    ) -> None:
        self._endpoint_url = endpoint_url
        self._max_retries = max_retries
        self._local = threading.local()
        self._translate_api_key = os.environ.get("GOOGLE_TRANSLATE_API_KEY", "").strip()
        self._gemini_api_key = os.environ.get("GEMINI_API_KEY", "").strip()
        if endpoint_url:
            self._mode = "custom"
        elif self._gemini_api_key:
            self._mode = "gemini"
        elif self._translate_api_key:
            self._mode = "gcloud_v2"
        else:
            self._mode = "gtx"
        if pacing_sec is None:
            if self._mode == "gtx":
                self._pacing_min_sec = 1.2
                self._pacing_max_sec = 2.0
            else:
                self._pacing_min_sec = 0.15
                self._pacing_max_sec = 0.15
        else:
            fixed = max(0.0, pacing_sec)
            self._pacing_min_sec = fixed
            self._pacing_max_sec = fixed

    @property
    def is_keyless_gtx(self) -> bool:
        return self._mode == "gtx"

    def translate_texts(self, texts: list[str], api_lang: str) -> list[str]:
        if not texts:
            return []
        if len(texts) == 1:
            return [self._request_single(texts[0], api_lang)]
        if self._mode == "gcloud_v2":
            return self._request_gcloud_v2(texts, api_lang)
        if self._mode == "gemini":
            return self._request_gemini(texts, api_lang)
        return self._request_marked_batch(texts, api_lang)

    def _pace(self) -> None:
        target_delay = (
            self._pacing_min_sec
            if self._pacing_min_sec == self._pacing_max_sec
            else random.uniform(self._pacing_min_sec, self._pacing_max_sec)
        )
        if target_delay <= 0:
            return
        last = getattr(self._local, "last_req_ts", 0.0)
        now = time.monotonic()
        wait = target_delay - (now - last)
        if wait > 0:
            time.sleep(wait)
        self._local.last_req_ts = time.monotonic()

    def _call_with_retry(self, fn):
        last_exc: Exception | None = None
        for attempt in range(self._max_retries + 1):
            self._pace()
            try:
                return fn()
            except urllib.error.HTTPError as exc:
                last_exc = exc
                if exc.code == 302:
                    raise RuntimeError(
                        "HTTP 302 redirect received from translate.googleapis.com (likely rate-limit/anti-bot gate). "
                        "Prior batches are saved in .translation_cache.sqlite; retry later or set "
                        "GOOGLE_TRANSLATE_API_KEY / GEMINI_API_KEY."
                    ) from exc
                if exc.code not in (429, 500, 502, 503, 504) or attempt >= self._max_retries:
                    raise
                retry_after = exc.headers.get("Retry-After") if exc.headers else None
                delay = (
                    float(retry_after)
                    if (retry_after and retry_after.isdigit())
                    else 1.5 * (2 ** attempt) + random.uniform(0.2, 0.8)
                )
                time.sleep(min(delay, 30.0))
            except (http.client.HTTPException, OSError, TimeoutError, ValueError) as exc:
                last_exc = exc
                self._reset_conn()
                if attempt >= self._max_retries:
                    raise
                time.sleep(min(1.5 * (2 ** attempt) + random.uniform(0.2, 0.8), 20.0))
        raise RuntimeError(f"Translation request failed: {last_exc}")

    def _get_conn(self) -> http.client.HTTPSConnection:
        conn = getattr(self._local, "conn", None)
        if conn is None:
            conn = http.client.HTTPSConnection("translate.googleapis.com", timeout=20)
            self._local.conn = conn
        return conn

    def _reset_conn(self) -> None:
        conn = getattr(self._local, "conn", None)
        if conn is not None:
            try:
                conn.close()
            except OSError:
                pass
            self._local.conn = None

    def _post_gtx(self, payload_text: str, api_lang: str) -> str:
        form_body = urllib.parse.urlencode(
            {"client": "gtx", "sl": "en", "tl": api_lang, "dt": "t", "q": payload_text}
        )
        headers = {
            "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
            "User-Agent": "1337Budget-i18n/1.0",
            "Connection": "close" if self._endpoint_url else "keep-alive",
        }
        if self._endpoint_url:
            req = urllib.request.Request(
                self._endpoint_url,
                data=form_body.encode("utf-8"),
                headers=headers,
                method="POST",
            )
            with _NO_REDIRECT_OPENER.open(req, timeout=20) as resp:
                raw = resp.read().decode("utf-8")
        else:
            conn = self._get_conn()
            conn.request("POST", "/translate_a/single", body=form_body, headers=headers)
            resp = conn.getresponse()
            raw_bytes = resp.read()
            if resp.status != 200:
                self._reset_conn()
                raise urllib.error.HTTPError(
                    "https://translate.googleapis.com/translate_a/single",
                    resp.status,
                    resp.reason,
                    resp.headers,
                    None,
                )
            raw = raw_bytes.decode("utf-8")

        parsed = json.loads(raw)
        segments = parsed[0] if isinstance(parsed, list) and parsed else []
        return "".join(seg[0] for seg in segments if isinstance(seg, list) and seg and seg[0])

    def _request_single(self, text: str, api_lang: str) -> str:
        if self._mode == "gcloud_v2":
            return self._request_gcloud_v2([text], api_lang)[0]
        if self._mode == "gemini":
            return self._request_gemini([text], api_lang)[0]
        return self._call_with_retry(lambda: self._post_gtx(text, api_lang)).strip()

    def _request_marked_batch(self, texts: list[str], api_lang: str) -> list[str]:
        payload = "\n".join(f"\u27e6X1337I{i}\u27e7 {t}" for i, t in enumerate(texts))
        raw_out = self._call_with_retry(lambda: self._post_gtx(payload, api_lang))
        parsed = _parse_marked_batch(raw_out, len(texts))
        if parsed is not None:
            return parsed
        results: list[str] = []
        partial = _parse_marked_partial(raw_out, len(texts))
        for i, original in enumerate(texts):
            if i in partial:
                results.append(partial[i])
            else:
                results.append(self._call_with_retry(lambda o=original: self._post_gtx(o, api_lang)).strip())
        return results

    def _request_gcloud_v2(self, texts: list[str], api_lang: str) -> list[str]:
        url = (
            "https://translation.googleapis.com/language/translate/v2?"
            + urllib.parse.urlencode({"key": self._translate_api_key})
        )
        body = json.dumps({"q": texts, "source": "en", "target": api_lang, "format": "text"}).encode("utf-8")

        def run() -> list[str]:
            req = urllib.request.Request(
                url,
                data=body,
                headers={"Content-Type": "application/json; charset=UTF-8"},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=30) as resp:
                data = json.loads(resp.read().decode("utf-8"))
            items = data["data"]["translations"]
            return [item["translatedText"] for item in items]

        return self._call_with_retry(run)

    def _request_gemini(self, texts: list[str], api_lang: str) -> list[str]:
        url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent"
        prompt = (
            f"Translate each English UI string in the JSON array below into BCP-47 locale '{api_lang}'. "
            "Preserve every marker like \u27e6X1337T0\u27e7, \u27e6X1337NL\u27e7, [[T0]], [[NL]], and numbers exactly verbatim. "
            "Return ONLY a JSON array of translated strings of identical length.\n"
            + json.dumps(texts, ensure_ascii=False)
        )
        body = json.dumps(
            {
                "contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {"responseMimeType": "application/json"},
            }
        ).encode("utf-8")

        def run() -> list[str]:
            req = urllib.request.Request(
                url,
                data=body,
                headers={
                    "Content-Type": "application/json; charset=UTF-8",
                    "x-goog-api-key": self._gemini_api_key,
                },
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=45) as resp:
                data = json.loads(resp.read().decode("utf-8"))
            txt = data["candidates"][0]["content"]["parts"][0]["text"]
            arr = json.loads(txt)
            if not isinstance(arr, list) or len(arr) != len(texts):
                raise ValueError("Gemini returned unexpected JSON array length")
            return [str(x) for x in arr]

        return self._call_with_retry(run)


def _parse_marked_partial(raw_out: str, expected_count: int) -> dict[int, str]:
    matches = list(MARKER_PREFIX_RE.finditer(raw_out))
    result: dict[int, str] = {}
    for pos, match in enumerate(matches):
        idx = int(match.group(1))
        if not (0 <= idx < expected_count):
            continue
        start = match.end()
        end = matches[pos + 1].start() if pos + 1 < len(matches) else len(raw_out)
        val = raw_out[start:end].strip()
        if idx not in result and val:
            result[idx] = val
    return result


def _parse_marked_batch(raw_out: str, expected_count: int) -> list[str] | None:
    partial = _parse_marked_partial(raw_out, expected_count)
    if len(partial) != expected_count:
        return None
    return [partial[i] for i in range(expected_count)]


def _build_batches(items: list[tuple[str, str]], batch_size: int, max_chars: int = 3500) -> list[list[tuple[str, str]]]:
    batches: list[list[tuple[str, str]]] = []
    cur: list[tuple[str, str]] = []
    cur_len = 0
    for digest, text in items:
        item_len = len(text) + 14
        if cur and (len(cur) >= batch_size or cur_len + item_len > max_chars):
            batches.append(cur)
            cur = []
            cur_len = 0
        cur.append((digest, text))
        cur_len += item_len
    if cur:
        batches.append(cur)
    return batches


def _load_existing_locale_file(xml_path: Path) -> dict[str, dict]:
    if not xml_path.is_file():
        return {}
    result: dict[str, dict] = {}
    try:
        root = ET.parse(xml_path).getroot()
    except ET.ParseError:
        return {}
    for child in root:
        name = child.attrib.get("name", "")
        if not name:
            continue
        if child.tag == "string":
            val, _ = unescape_android_xml_text(child.text or "")
            result[f"string:{name}"] = {"value": val}
        elif child.tag == "plurals":
            qty_map: dict[str, str] = {}
            for item in child.findall("item"):
                q = item.attrib.get("quantity", "")
                if q:
                    val, _ = unescape_android_xml_text(item.text or "")
                    qty_map[q] = val
            if qty_map:
                result[f"plurals:{name}"] = {"quantities": qty_map}
    return result


def _expected_files_by_name(entries: dict[str, dict]) -> dict[str, list[dict]]:
    grouped: dict[str, list[dict]] = defaultdict(list)
    for entry in entries.values():
        grouped[entry["file"]].append(entry)
    return dict(grouped)


def _find_missing_locale_files(res_dir: Path, files_by_name: dict[str, list[dict]]) -> set[str]:
    missing_folders: set[str] = set()
    expected_names = set(files_by_name.keys())
    for folder_name, _api_lang in TARGET_LOCALES:
        folder_dir = res_dir / folder_name
        if not folder_dir.is_dir():
            missing_folders.add(folder_name)
            continue
        for fname in expected_names:
            if not (folder_dir / fname).is_file():
                missing_folders.add(folder_name)
                break
    return missing_folders


def _translate_api_locale(
    api_lang: str,
    jobs: dict[str, str],
    cache: TranslationCache,
    translator: HttpTranslator,
    batch_size: int,
    debug_fallback: bool,
    offline: bool = False,
) -> tuple[str, dict[str, str], bool]:
    """Translate all uncached shielded probes for one API language."""
    cached = cache.load_for_locale(api_lang, set(jobs.keys()))
    missing_items = [(h, t) for h, t in jobs.items() if h not in cached]
    if not missing_items:
        return api_lang, cached, False

    if offline:
        results = dict(cached)
        for h, t in missing_items:
            results[h] = t
        return api_lang, results, True

    used_fallback = False
    batches = _build_batches(missing_items, batch_size=batch_size)
    results = dict(cached)
    for batch in batches:
        texts = [t for _, t in batch]
        try:
            translated_list = translator.translate_texts(texts, api_lang)
        except Exception as exc:
            if not debug_fallback:
                raise RuntimeError(f"[{api_lang}] translation failed: {exc}") from exc
            used_fallback = True
            for h, t in batch:
                results[h] = t
            continue
        pairs: list[tuple[str, str]] = []
        for (h, _orig), tr_text in zip(batch, translated_list):
            results[h] = tr_text
            pairs.append((h, tr_text))
        cache.put_many(api_lang, pairs)
    return api_lang, results, used_fallback


def drain_pending(
    res_dir: Path,
    lock_file: Path,
    pending_file: Path,
    cache_file: Path,
    mode: str = "strict",
    endpoint_url: str | None = None,
    workers: int | None = None,
    batch_size: int = 45,
    pacing_sec: float | None = None,
    offline: bool = False,
) -> int:
    debug_fallback = mode == "debug"
    if offline and not debug_fallback:
        raise ValueError("--offline is only allowed with --mode debug")
    t0 = time.perf_counter()

    pending = stage_changes(res_dir=res_dir, lock_file=lock_file, pending_file=pending_file)
    values_dir = res_dir / "values"
    current_entries, glossary = parse_base_resources(values_dir)
    files_by_name = _expected_files_by_name(current_entries)
    missing_folders = _find_missing_locale_files(res_dir, files_by_name)
    source_digests = compute_source_files_sha256(values_dir)

    if not pending and not missing_folders:
        lock_data = read_json(lock_file)
        if lock_data.get("source_files_sha256") != source_digests and lock_data.get("entries"):
            lock_data["source_files_sha256"] = source_digests
            write_json(lock_file, lock_data)
        print(f"translate_pending: queue empty, all {len(TARGET_LOCALES)} folders present ({(time.perf_counter() - t0)*1000:.1f} ms)")
        return 0

    if (
        debug_fallback
        and not offline
        and not missing_folders
        and pending.get("debug_fallback_synced_sha256") == source_digests
    ):
        print(
            f"translate_pending: debug fallback already synced for current source hashes ({(time.perf_counter() - t0)*1000:.1f} ms)"
        )
        return 0

    glossary_re = build_glossary_regex(glossary)
    upserts: dict[str, dict] = pending.get("upsert", {}) if isinstance(pending.get("upsert"), dict) else {}
    deletes: list[dict] = pending.get("delete", []) if isinstance(pending.get("delete"), list) else []

    # Build translation specs per target folder. If a folder is missing files, hydrate all entries.
    existing_by_folder_file: dict[tuple[str, str], dict[str, dict]] = {}
    entries_needed_by_folder: dict[str, dict[str, dict]] = {}
    for folder_name, _api_lang in TARGET_LOCALES:
        needed: dict[str, dict] = dict(upserts)
        if folder_name in missing_folders:
            for eid, entry in current_entries.items():
                if not (res_dir / folder_name / entry["file"]).is_file():
                    needed[eid] = entry
        for fname in files_by_name:
            existing_map = _load_existing_locale_file(res_dir / folder_name / fname)
            existing_by_folder_file[(folder_name, fname)] = existing_map
        entries_needed_by_folder[folder_name] = needed

    # Collect unique shielded probes per api_lang (dedupes tl and b+fil automatically).
    probes_by_api_lang: dict[str, dict[str, str]] = defaultdict(dict)
    # Track direct fallback shielded probes in case plural word-form drops a digit.
    plural_probe_meta: dict[tuple[str, str, str], dict] = {}
    string_probe_meta: dict[str, tuple[str, list[str], str]] = {}

    for folder_name, api_lang in TARGET_LOCALES:
        qty_set = get_cldr_quantities(folder_name)
        for eid, entry in entries_needed_by_folder[folder_name].items():
            if entry["type"] == "string":
                src = entry["value"]
                shielded, tokens = shield_text(src, glossary_re=glossary_re)
                h = text_sha256(shielded)
                string_probe_meta[eid] = (shielded, tokens, h)
                if has_translatable_letters(shielded):
                    probes_by_api_lang[api_lang][h] = shielded
            elif entry["type"] == "plurals":
                en_q = entry["quantities"]
                for qty in qty_set:
                    shielded, tokens, target_spec, rep_int, template = prepare_plural_probe(
                        en_q, qty, glossary_re=glossary_re
                    )
                    h = text_sha256(shielded)
                    plural_probe_meta[(folder_name, eid, qty)] = {
                        "shielded": shielded,
                        "tokens": tokens,
                        "target_spec": target_spec,
                        "rep_int": rep_int,
                        "template": template,
                        "hash": h,
                    }
                    if has_translatable_letters(shielded):
                        probes_by_api_lang[api_lang][h] = shielded

    cache = TranslationCache(cache_file)
    translator = HttpTranslator(endpoint_url=endpoint_url, pacing_sec=pacing_sec)
    if workers is None:
        effective_workers = 1 if translator.is_keyless_gtx else 4
    else:
        effective_workers = max(1, workers)
    translated_by_api_lang: dict[str, dict[str, str]] = {}
    any_fallback = False

    try:
        api_langs = sorted(probes_by_api_lang.keys())
        total_langs = len(api_langs)
        if total_langs > 0:
            max_w = 1 if offline else max(1, min(effective_workers, total_langs))
            print(
                f"translate_pending: {'hydrating offline' if offline else 'translating'} "
                f"{total_langs} API locales ({sum(len(v) for v in probes_by_api_lang.values())} probes, "
                f"backend={translator._mode}, workers={max_w}, batch={batch_size})"
            )
            with ThreadPoolExecutor(max_workers=max_w) as pool:
                futures = {
                    pool.submit(
                        _translate_api_locale,
                        api_lang,
                        probes_by_api_lang[api_lang],
                        cache,
                        translator,
                        batch_size,
                        debug_fallback,
                        offline,
                    ): api_lang
                    for api_lang in api_langs
                }
                done_count = 0
                for fut in as_completed(futures):
                    api_lang, res_map, used_fb = fut.result()
                    translated_by_api_lang[api_lang] = res_map
                    if used_fb:
                        any_fallback = True
                    done_count += 1
                    print(f"translate_pending: [{done_count}/{total_langs}] {api_lang} ready (fallback={used_fb})", flush=True)

        # Resolve per-folder translations, repairing spelled-out plurals or dropped tokens.
        extra_fallback_cache: dict[tuple[str, str], str] = {}
        validation_errors: list[str] = []
        rendered_files: dict[tuple[str, str], str] = {}

        deleted_ids_by_file: dict[str, set[str]] = defaultdict(set)
        for item in deletes:
            deleted_ids_by_file[item.get("file", "")].add(item["id"])

        for folder_name, api_lang in TARGET_LOCALES:
            res_map = translated_by_api_lang.get(api_lang, {})
            folder_translations: dict[str, dict] = {}
            for fname, f_entries in files_by_name.items():
                existing = dict(existing_by_folder_file.get((folder_name, fname), {}))
                for del_id in deleted_ids_by_file.get(fname, set()):
                    existing.pop(del_id, None)
                for del_id in deleted_ids_by_file.get("", set()):
                    existing.pop(del_id, None)

                for entry in f_entries:
                    eid = entry["id"]
                    if eid not in entries_needed_by_folder[folder_name] and eid in existing:
                        folder_translations[eid] = existing[eid]
                        continue
                    if entry["type"] == "string":
                        src = entry["value"]
                        meta = string_probe_meta.get(eid)
                        if meta is None:
                            shielded, tokens = shield_text(src, glossary_re=glossary_re)
                            h = text_sha256(shielded)
                        else:
                            shielded, tokens, h = meta
                        raw_tr = res_map.get(h, shielded)
                        unshielded = unshield_text(raw_tr, tokens)
                        if not verify_placeholder_parity(src, unshielded):
                            repaired = _retry_shielded_single(
                                src, api_lang, glossary_re, cache, translator, extra_fallback_cache, debug_fallback, offline
                            )
                            if repaired is not None and verify_placeholder_parity(src, repaired):
                                unshielded = repaired
                            else:
                                unshielded = src
                                any_fallback = True
                        folder_translations[eid] = {"value": unshielded}
                    elif entry["type"] == "plurals":
                        qty_out: dict[str, str] = {}
                        for qty in get_cldr_quantities(folder_name):
                            meta = plural_probe_meta[(folder_name, eid, qty)]
                            raw_tr = res_map.get(meta["hash"], meta["shielded"])
                            restored = restore_plural_probe(
                                raw_tr,
                                meta["tokens"],
                                meta["target_spec"],
                                meta["rep_int"],
                            )
                            if restored is None or not verify_placeholder_parity(meta["template"], restored):
                                repaired = _retry_shielded_single(meta["template"], api_lang, glossary_re, cache, translator, extra_fallback_cache, debug_fallback, offline)
                                if repaired is not None and verify_placeholder_parity(meta["template"], repaired):
                                    restored = repaired
                                else:
                                    restored = meta["template"]
                                    any_fallback = True
                            qty_out[qty] = restored
                        folder_translations[eid] = {"quantities": qty_out}

                xml_text = render_locale_xml(f_entries, folder_translations, folder_name)
                errs = validate_locale_xml(xml_text, f_entries, folder_name)
                if errs:
                    validation_errors.extend(errs)
                rendered_files[(folder_name, fname)] = xml_text

        if validation_errors:
            for err in validation_errors[:30]:
                print(f"VALIDATION ERROR: {err}", file=sys.stderr)
            raise RuntimeError(f"Validation failed with {len(validation_errors)} errors; queue not cleared.")

        # Write all validated locale files and prune stale files whose English base vanished.
        for (folder_name, fname), xml_text in rendered_files.items():
            atomic_write_text(res_dir / folder_name / fname, xml_text)
        expected_fnames = set(files_by_name.keys())
        for folder_name, _api_lang in TARGET_LOCALES:
            folder_dir = res_dir / folder_name
            if not folder_dir.is_dir():
                continue
            for existing_file in folder_dir.glob("strings*.xml"):
                if existing_file.name not in expected_fnames:
                    existing_file.unlink()
        for legacy_folder in ("values-no", "values-zh"):
            legacy_dir = res_dir / legacy_folder
            if not legacy_dir.is_dir():
                continue
            for existing_file in legacy_dir.glob("strings*.xml"):
                existing_file.unlink()
            try:
                legacy_dir.rmdir()
            except OSError:
                pass
    finally:
        cache.close()

    if any_fallback and debug_fallback:
        updated_pending = dict(pending)
        updated_pending["debug_fallback_synced_sha256"] = source_digests
        write_json(pending_file, updated_pending)
        print(
            "translate_pending: debug offline fallback applied; pending_translations.json and lock preserved.",
            file=sys.stderr,
        )
        return 0

    lock_payload = {
        "schema_version": 1,
        "source_files_sha256": source_digests,
        "entries": current_entries,
    }
    write_json(lock_file, lock_payload)
    write_json(pending_file, {})
    print(
        f"translate_pending: validated {len(TARGET_LOCALES)} folders, updated lock, cleared queue ({time.perf_counter() - t0:.2f}s)"
    )
    return 0


def _retry_shielded_single(
    source_text: str,
    api_lang: str,
    glossary_re: re.Pattern[str] | None,
    cache: TranslationCache,
    translator: HttpTranslator,
    memo: dict[tuple[str, str], str],
    debug_fallback: bool,
    offline: bool = False,
) -> str | None:
    alt_shielded, alt_tokens = shield_text(source_text, glossary_re=glossary_re, alt_style=True)
    h = text_sha256(f"ALT::{alt_shielded}")
    key = (api_lang, h)
    if key in memo:
        return memo[key]
    cached = cache.load_for_locale(api_lang, {h})
    if h in cached:
        restored = unshield_text(cached[h], alt_tokens, alt_style=True)
        if verify_placeholder_parity(source_text, restored):
            memo[key] = restored
            return restored
    if offline:
        return None
    if not has_translatable_letters(alt_shielded):
        return source_text
    try:
        raw_out = translator.translate_texts([alt_shielded], api_lang)[0]
    except Exception:
        if debug_fallback:
            return None
        raise
    cache.put_many(api_lang, [(h, raw_out)])
    restored = unshield_text(raw_out, alt_tokens, alt_style=True)
    if verify_placeholder_parity(source_text, restored):
        memo[key] = restored
        return restored
    return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Drain pending_translations.json across all 59 ML Kit languages.")
    parser.add_argument("--res-dir", type=Path, default=default_res_dir())
    parser.add_argument("--lock-file", type=Path, default=default_lock_file())
    parser.add_argument("--pending-file", type=Path, default=default_pending_file())
    parser.add_argument("--cache-file", type=Path, default=default_cache_file())
    parser.add_argument("--endpoint-url", type=str, default=None)
    parser.add_argument("--mode", choices=("strict", "debug"), default="strict")
    parser.add_argument("--offline", action="store_true", help="Zero network requests; hydrate from cache + English fallback (debug mode only).")
    parser.add_argument("--workers", type=int, default=None)
    parser.add_argument("--batch-size", type=int, default=45)
    parser.add_argument("--pacing", type=float, default=None)
    args = parser.parse_args(argv)
    try:
        return drain_pending(
            res_dir=args.res_dir, lock_file=args.lock_file, pending_file=args.pending_file,
            cache_file=args.cache_file, mode=args.mode, endpoint_url=args.endpoint_url,
            workers=args.workers, batch_size=args.batch_size, pacing_sec=args.pacing,
            offline=args.offline,
        )
    except Exception as exc:
        print(f"translate_pending FAILED: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
