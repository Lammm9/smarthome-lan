# AGENTS.md

- **Architecture:** Rust core (`core/`) + UniFFI (`ffi-android/`) + Kotlin Android (`android/`).
- **Hard constraint:** NEVER read, edit, or refactor **Xiaomi** code unless explicitly requested.
- **Workflow:** Read only the files needed for the task. Prefer `rg` and `git diff` over heavy tools. Ignore `target/`, `build/`, and `.gradle/`.
- **Verification:** Always run `cargo check` before building the APK.
- **Output:** Be concise. Show only changes/diffs; never reprint entire long files.
