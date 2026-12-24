# Phase 0: Read-only Repository Monitor

## What it does
- Reads repository metadata and default branch information.
- Lists open pull requests and records exact head/base SHAs.
- Reads recent workflow runs, per-PR check runs, and review summaries.
- Attempts to read default-branch protection and records permission/visibility failures distinctly.
- Writes a JSON evidence report as a GitHub Actions artifact.

## What it cannot do
This phase cannot create branches, edit files, comment, approve, rerun workflows, change settings, deploy, or merge. Auto-merge is explicitly disabled.

## Run
- Push to `feat/autonomous-readonly-repository-monitor` to run the initial validation workflow.
- Or use Actions → Autonomous Read-only Repository Monitor → Run workflow.
- Download the `autonomous-monitor-*` artifact and inspect `autonomous-monitor-report.json`.

## Local validation
Requires Node.js 22:
```sh
node --test scripts/autonomous-engineering/monitor.test.mjs
GITHUB_TOKEN=<read-only-token> GITHUB_REPOSITORY=Khun19/RZ-Studio-V2 node scripts/autonomous-engineering/monitor.mjs
```

Use a token with read-only repository, pull-request, Actions, and checks access. Do not use a write-capable token for this monitor.

## Interpretation rules
- `not_configured_or_not_visible` and `forbidden_or_insufficient_permission` are not proof that branch protection is absent.
- Review REST summaries do not prove all review threads are resolved.
- Only the latest 30 open PRs are expanded and latest 30 workflow runs are included.
- A green CI check does not establish APK, emulator, physical-device, release, or production acceptance.
- This report is an observation snapshot, not merge authorization.

## Next phase gate
Before adding write-capable engineering actions, validate report accuracy, permissions, pagination, rate-limit behavior, token isolation, and adversarial input handling. Keep merge authority disabled until a separate deterministic policy evaluator and independent security tests exist.
