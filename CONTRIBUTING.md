# Contributing Guidelines

This project is developed collaboratively by the **Project Owner**, **Google Antigravity** (implementation and execution), and **ChatGPT** (architecture review, code review, and QA), with GitHub serving as the shared source of truth.

---

## Core Engineering Rules

1. **Architecture Integrity:** Never silently alter approved module boundaries, security guarantees, or database contracts. Propose changes in [docs/DECISIONS.md](docs/DECISIONS.md) first and wait for owner sign-off.
2. **No Untrusted Native Code Execution:** Extensions must never execute arbitrary `.dex` or unrestricted JVM/JNI code inside the host app's permission boundary. All extension calls must run through the sandboxed Extension Runtime defined in [docs/EXTENSION_API_SPEC.md](docs/EXTENSION_API_SPEC.md) and [docs/SECURITY_MODEL.md](docs/SECURITY_MODEL.md).
3. **Truthful Status Reporting:** Never mark a feature as implemented, tested, or verified unless the code exists and checks were run after the final edit.
4. **Repository Privacy & Secrets Hygiene:**
   - Never commit signing keystores, private Ed25519 keys, API tokens, cookies, credentials, or `local.properties`.
   - Keep repository visibility **PRIVATE** unless explicitly authorized by the project owner.
   - Never use `git push --force` on shared branches (`main` or active review branches).

---

## Branching & Pull Request Workflow

- **`main`**: Always holds reviewed, consistent documentation and passing code. Direct unreviewed feature pushes to `main` are discouraged after Phase 0 bootstrap.
- **Branch naming:**
  - `arch/<topic>` — Architecture or ADR updates
  - `feat/<module>-<summary>` — Feature or module implementation
  - `fix/<module>-<summary>` — Bug fixes
  - `docs/<topic>` — Documentation updates
  - `chore/<topic>` — Tooling, CI, or dependency updates
- **Substantial Changes:** Open a GitHub Issue first, implement on a branch, update [CHANGELOG.md](CHANGELOG.md) and [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md), and open a Pull Request using `.github/pull_request_template.md`.

---

## Commit Message Standard

Use Conventional Commits with module or doc scope:

```text
<type>(<scope>): <imperative summary>

- Why / context
- Files or ADRs impacted
- Verification run (or explicit Phase 0 docs-only note)
```

Common types: `docs`, `feat`, `fix`, `refactor`, `test`, `build`, `ci`, `chore`, `security`.

---

## AI Collaborator Handoff Checklist

Before ending any development or review phase:

1. Record architectural choices in [docs/DECISIONS.md](docs/DECISIONS.md).
2. Summarize completed changes in [CHANGELOG.md](CHANGELOG.md).
3. Update [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md) with:
   - Exact file paths modified.
   - Latest commit hash.
   - Executed verification commands and results.
   - Open questions or items needing owner approval.
4. Ensure ChatGPT can review the repository state solely from committed files, issues, and PRs without needing private chat history.
