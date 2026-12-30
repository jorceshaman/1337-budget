"""Diff base English strings*.xml against master_strings_lock.json and stage pending_translations.json."""

from __future__ import annotations

import argparse
from pathlib import Path
import sys
import time

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from i18n_common import (  # noqa: E402
    compute_source_files_sha256,
    default_lock_file,
    default_pending_file,
    default_res_dir,
    parse_base_resources,
    read_json,
    write_json,
)


def stage_changes(
    res_dir: Path,
    lock_file: Path,
    pending_file: Path,
    force_full_diff: bool = False,
) -> dict:
    """Compute upsert/delete diff against master_strings_lock.json and write pending_translations.json."""
    values_dir = res_dir / "values"
    if not values_dir.is_dir():
        raise FileNotFoundError(f"Base values directory not found: {values_dir}")

    source_digests = compute_source_files_sha256(values_dir)
    lock_data = read_json(lock_file)
    if (
        not force_full_diff
        and lock_data.get("source_files_sha256") == source_digests
        and pending_file.is_file()
    ):
        existing_pending = read_json(pending_file)
        if not existing_pending:
            return existing_pending

    current_entries, _glossary = parse_base_resources(values_dir)
    locked_entries: dict = lock_data.get("entries", {}) if isinstance(lock_data.get("entries"), dict) else {}

    upsert: dict[str, dict] = {}
    deletes: list[dict] = []

    for entry_id, entry in current_entries.items():
        prev = locked_entries.get(entry_id)
        if not isinstance(prev, dict) or prev.get("sha256") != entry["sha256"]:
            if isinstance(prev, dict) and prev.get("file") and prev.get("file") != entry["file"]:
                deletes.append(
                    {
                        "id": entry_id,
                        "type": prev.get("type", entry["type"]),
                        "name": prev.get("name", entry["name"]),
                        "file": prev["file"],
                    }
                )
            upsert[entry_id] = entry

    for entry_id, prev in locked_entries.items():
        if entry_id not in current_entries and isinstance(prev, dict):
            deletes.append(
                {
                    "id": entry_id,
                    "type": prev.get("type", entry_id.split(":", 1)[0]),
                    "name": prev.get("name", entry_id.split(":", 1)[-1]),
                    "file": prev.get("file", ""),
                }
            )

    deletes.sort(key=lambda d: (d.get("file", ""), d["id"]))

    if not upsert and not deletes:
        pending: dict = {}
    else:
        pending = {"upsert": upsert, "delete": deletes}
        prev_pending = read_json(pending_file)
        if prev_pending.get("debug_fallback_synced_sha256") == source_digests:
            pending["debug_fallback_synced_sha256"] = source_digests

    write_json(pending_file, pending)
    return pending


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Stage added, modified, and deleted English XML strings for 59-language translation."
    )
    parser.add_argument("--res-dir", type=Path, default=default_res_dir())
    parser.add_argument("--lock-file", type=Path, default=default_lock_file())
    parser.add_argument("--pending-file", type=Path, default=default_pending_file())
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args(argv)

    t0 = time.perf_counter()
    pending = stage_changes(
        res_dir=args.res_dir,
        lock_file=args.lock_file,
        pending_file=args.pending_file,
        force_full_diff=args.force,
    )
    elapsed_ms = (time.perf_counter() - t0) * 1000.0
    up_count = len(pending.get("upsert", {}))
    del_count = len(pending.get("delete", []))
    print(f"stage_string_changes: {up_count} upsert, {del_count} delete ({elapsed_ms:.1f} ms)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
