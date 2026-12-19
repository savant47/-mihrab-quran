# Mihrabi Quran (`savant47/-mihrab-quran`) — Permanent AI Instructions

These instructions apply to **every** AI coding session working in this repository (especially from Termux where local Gradle/JDK may be unavailable).

## 1. Pre-Push Verification (Mandatory)
Before committing or pushing any Kotlin change:
- Verify **balanced delimiters** (`{}`, `()`, `[]`), string literals, and comments across every modified `.kt` file.
- Verify **all imports** exist and there are no duplicates or unused/conflicting names.
- Verify **symbol references & shadowing** carefully — especially Compose scopes (e.g., never shadow `DrawScope.density` with `val density = LocalDensity.current`; prefer `12.dp.toPx()` inside `DrawScope`).
- Verify **data class fields & nullability** against their definitions before referencing properties.
- Verify **API compatibility** for `minSdk = 24` and `compileSdk = targetSdk = 36`.
- Check `git status` and `git diff --stat` to confirm no protected files were modified.

## 2. Mandatory Post-Push CI Watch & Auto-Fix Loop
After **every** `git push`, ALWAYS run:
```bash
bash scripts/ci_watch.sh
```
- `scripts/ci_watch.sh` dynamically reads `HEAD` SHA, `owner/repo` from `origin`, and credentials from `git credential fill` (never hardcode or print tokens!).
- It polls GitHub Actions until completion and prints either `CI_SUCCESS` (exit `0`) or the exact `e: file:///`, `FAILURE:`, `What went wrong:`, and `> Task ... FAILED` lines (exit `1`).
- **If it exits non-zero:** read the exact compiler/Gradle errors printed, fix them cleanly without reverting requested features, commit, push, and re-run `bash scripts/ci_watch.sh` (**up to 3 attempts**) until `CI_SUCCESS` is achieved.
- **NEVER report a task as finished while CI is still failing.**

## 3. Permanent Project Guardrails
- **NEVER break or touch:**
  - `.github/workflows/android_build.yml`
  - `app/build.gradle.kts` strict `+1` versioning scheme
  - Release signing configs (`signing_key.b64` / `my-upload-key.jks` / `debug.keystore`)
  - Persistent Quran storage (`OfflineQuranDatabase`, `LocalKhatmaStorage`, backup/restore format)
  - Fast GitHub in-app updater (`GitHubAppUpdateManager.kt`)
  - Diagnostic logger (`AppDiagnosticLogger.kt`)
- **Security:** Never hardcode, echo, log, or commit GitHub tokens, passwords, or secrets.
- **Maintainability:** Prefer extracting new helpers, layout engines, or UI sections into small, focused `.kt` files instead of further bloating large files like `QuranReaderScreen.kt`.
- **Performance:** Keep Mushaf swipe speed fast (`CACHE_HIT`), keep heavy JSON/DB/file/audio/prefs/layout work off the UI thread (`Dispatchers.IO` / `Dispatchers.Default`), and use `LazyColumn` with stable `key`s for long lists.
