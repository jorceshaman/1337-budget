# 1337Budget Agent Instructions

## Localization Workflow (59 ML Kit Languages / 60 Android `values-*` Folders)

- Keep all user-facing text in base English resources under `app/src/main/res/values/strings*.xml` (`strings.xml` or split `strings_*.xml`).
- Use numbered positional format placeholders (`%1$s`, `%2$d`, never bare `%s`/`%d`) and Android `<plurals>` for count-dependent strings.
- Mark non-translatable brand names, URLs, symbols, and format constants with `translatable="false"` in base `app/src/main/res/values/strings*.xml`.
- **Never hand-edit** generated locale folders under `app/src/main/res/values-*/`.
- During intermediate code and test passes:
  - Edit only base `app/src/main/res/values/strings*.xml`.
  - Run `python tools/i18n/stage_string_changes.py` to queue added, modified, and deleted keys into `tools/i18n/pending_translations.json`.
  - Run fast English-only verification via:
    ```powershell
    .\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest "-Dorg.gradle.logging.level=warn" --console=plain
    ```
    (`:app:translatePendingStrings` is intentionally skipped for compile-only and unit-test-only invocations.)
- Scope all string resource searches (`rg -n --` / `git grep -n --`) to `app/src/main/res/values/` rather than `app/src/main/res/` so generated `values-*/` folders never pollute results.
- Let `:app:translatePendingStrings` drain `tools/i18n/pending_translations.json` automatically before `:app:lintDebug`, `:app:assembleDebug`, `:app:mergeDebugResources`, `:app:assembleRelease`, `:app:mergeReleaseResources`, or `:app:checkHardcodedStrings`:
  - Uses `gemini-3.1-flash-lite` when `GEMINI_API_KEY` is set in the host environment (prioritized ahead of `GOOGLE_TRANSLATE_API_KEY` and keyless `gtx`), backed by the local SQLite translation memory at `tools/i18n/.translation_cache.sqlite` (gitignored and excluded from AI context).
  - Fans out across all 60 Android resource folders covering the 59 ML Kit languages (`values-iw`, `values-in`, `values-nb`, `values-tl` + mirrored `values-b+fil`, `values-zh-rCN` + `values-zh-rTW`, and standard qualifiers), preserving split `strings*.xml` filenames, pruning deleted keys and legacy `values-no`/`values-zh` folders, updating `tools/i18n/master_strings_lock.json`, and resetting `tools/i18n/pending_translations.json` to `{}`.
  - Uses `--mode strict` for Release, Lint, `checkHardcodedStrings`, `check`, `build`, and standalone runs; allows `--mode debug` fallback (and `--offline` when Gradle runs offline) only on Debug build invocations without Release/Lint tasks.
- Android 13+ per-app language preferences use `android:localeConfig="@xml/locales_config"` with `android:supportsRtl="true"` in `app/src/main/AndroidManifest.xml` (do not also enable `generateLocaleConfig = true`).

## Windows PowerShell 5.1 Command Hygiene

- Use `;` with `$LASTEXITCODE` checks instead of `&&` or `||`.
- Always pass explicit file or directory paths to `rg -n --` and `git grep -n --` so `stdin` cannot hang.
- In PowerShell 5.1, avoid bare double quotes (`"`) inside single-quoted `rg` regex patterns; use `\x22` instead.
- Do not delete or check in `tools/i18n/.translation_cache.sqlite*`.
