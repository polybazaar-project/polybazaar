---
name: code-review
description: Team checklist for reviewing a pull request in PolyBazaar, whether written by a teammate or an AI agent
---
<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
<!-- Co-authored-by: Copilot (Auto) -->

Read the whole diff and the surrounding code, then review against AGENTS.md and these points. Report each as OK or ISSUE, and do not approve what you cannot review.

- **Scope:** the PR does one task; unrelated changes are split out.
- **Tests:** new behavior has tests that assert behavior (not just that code runs), including edge cases and failures; CI is green.
- **Architecture:** MVVM holds; ViewModels do not import Firebase or repository implementations.
- **Offline:** the feature still works, or degrades cleanly, without a connection.
- **Overlap:** a result that arrives after the input changed cannot overwrite newer state, and two edits at once do not silently lose one: they merge, or the overwrite is deliberate.
- **Leaving early:** leaving the screen, or the app being killed, before an operation finishes leaves no half-written data or stuck state.
- **Theme and text:** composables take text from string resources in `res/values/`, add no new `Color(0x…)` literals (colours come from the theme in `ui/theme/`), and take text styles from `MaterialTheme.typography` where it defines one.
- **Sonar:** every SonarCloud issue on new code (linked from the SonarCloud check in `gh pr checks`) is fixed, or marked Accepted or False positive in SonarCloud with a comment explaining why.
- **Security:** no secrets or `google-services.json`; Firestore/Storage rules cover new data.
- **Docs:** `ARCHITECTURE.md` still matches the code, including any new or renamed package, type it names, collection, Storage path, process-wide object, offline mechanism or Cloud Function.
- **Clarity:** names and commit messages explain the change; no dead code or over-engineering.
- **AI acknowledgement:** every file an agent touched carries its `Co-authored-by` header where AGENTS.md requires one, and the PR's **AI use** section names the agent and what it did.

An approval covers only the commits it saw: on a re-review, read every commit since your last approval before approving again.

Comment on the code, not the author. Prefix each comment with `Important`, `Question` or `Nitpick`, and include something positive when it applies. Write in English.
