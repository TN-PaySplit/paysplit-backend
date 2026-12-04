---
name: paysplit-pr-review-and-docs
description: Use before committing changes, opening a pull request, or completing a major feature or architectural decision in paysplit-backend.
---

# PaySplit Backend PR Review & Documentation Standards

## 1. Pre-Commit / Pre-PR Checks
1. Inspect `git diff --stat` and `git diff` to ensure zero `.env` files, secrets, or unrelated edits.
2. Verify Hexagonal boundaries: confirm domain packages have zero imports from `com.paysplit.integration.*`.
3. Run `./mvnw verify` (or `./mvnw test` if Docker/Testcontainers unavailable, noting exact scope).
4. Invoke `.agents/agents/fintech-security-reviewer.md` on any changes touching ledger, splits, auth, KYC, webhooks, or admin flows.

## 2. Commit & Documentation Hygiene
- Use Conventional Commits: `feat(split): ...`, `fix(ledger): ...`, `chore(ci): ...`, `docs(adr): ...`.
- Record significant architectural decisions as numbered ADRs in `docs/adr/000N-title.md`.
- Keep `README.md`, `docs/architecture.md`, and `docs/TOOL_CHOICES.md` (required TN assessment deliverable) accurate whenever stack choices, environment variables, or run commands change.
