# Universal Autonomous Software Engineering Platform

**Status:** Architecture baseline / implementation plan  
**Initial proving repository:** `Khun19/RZ-Studio-V2`  
**Expansion targets:** `Khun19/Universal-ZIP-to-APK-Builder`, Vision AI repositories, then other explicitly authorized repositories.

## 1. Mission

Build a reusable engineering control plane that can understand a repository, plan and execute bounded engineering work, validate changes, recover from routine failures, and manage pull requests with verifiable evidence. It must support multiple project types through a shared core and project-specific adapters.

This document defines intended requirements. A capability is not considered implemented merely because it is specified here.

## 2. Core architecture

- **Repository Registry:** tracks authorized repositories, default branches, ownership, project classification, allowed operations, and policy profile.
- **Repository Intelligence:** inspects source layout, manifests, build systems, tests, workflows, dependencies, architecture notes, and recent change history.
- **Project Planner:** converts approved goals into milestones, dependency-aware tasks, acceptance criteria, risk levels, and bounded execution plans.
- **Engineering Core:** coordinates implementation, debugging, refactoring, documentation, and migration tasks.
- **Adapter Layer:** supplies project-specific build, test, packaging, runtime, device, and release commands.
- **Quality and Security Gate:** independently validates code, tests, dependencies, secrets, licenses, provenance, and policy requirements.
- **PR and Merge Controller:** manages branches and PR lifecycle; merge authority is deterministic and evidence-based.
- **Operations and Recovery:** handles bounded retries, durable task state, watchdog reconciliation, rollback plans, and incident workflows.
- **Engineering Knowledge Base:** stores repository-scoped architecture decisions, known failures, validated fixes, and evidence references.
- **Audit and Reporting:** records every action, actor/agent, input revision, output revision, command, result, artifact digest, and approval.

## 3. Repository isolation and project adapters

Each repository must have an independent policy profile and execution boundary. A failure, secret, credential, artifact, or permission in one repository must not leak into another.

Initial adapter families:
- Android/Kotlin/Gradle: wrapper verification, unit tests, APK/AAB build, APK validation, API-level emulator tests, device evidence, signing/provenance.
- ZIP-to-APK/build systems: archive safety, path traversal and symlink checks, decompression/resource limits, isolated untrusted builds, APK validation, reproducibility and provenance.
- Web/Node/Python and other stacks: added only after their build, test, security, artifact, and deployment contracts are explicitly defined.

Adapters must declare supported operations and required evidence. Unknown stacks begin in read-only discovery mode.

## 4. Autonomous engineering lifecycle

1. Discover repository and confirm authorization.
2. Read current default-branch SHA, working tree/branch state, open PRs, reviews, checks, workflow definitions, dependencies, and project documentation.
3. Classify project type, architecture, maturity, risks, and existing work.
4. Convert the goal into tasks with explicit acceptance criteria and dependency order.
5. Create an isolated working branch from a verified base SHA.
6. Implement the smallest coherent change; do not overwrite unrelated work.
7. Run targeted tests, full relevant regression tests, security checks, and adapter validations.
8. Produce an evidence bundle tied to exact source and artifact digests.
9. Open or update a PR with scope, root cause, fix, tests, limitations, and evidence.
10. Revalidate the exact PR head, base relationship, reviews, unresolved threads, required checks, ruleset, and risk policy.
11. Merge only when every configured gate is satisfied.
12. Verify the actual merge commit and post-merge health; otherwise block and preserve recovery state.

Required engineering loop: **Root Cause → Fix → Retest → Evidence**.

## 5. Deterministic governance and safety

The language model may analyze, plan, implement, and recommend. It must not be the final authority for security or merge eligibility. A deterministic policy evaluator must decide whether an operation is permitted.

Default-deny controls:
- No direct push to protected/default branches.
- No force push, destructive reset/clean, history rewrite, or deletion of user work.
- No automatic approval or self-approval.
- No branch-protection, ruleset, repository-permission, secret, or billing changes.
- No production deployment, release signing, data deletion, or irreversible migration without explicit human authorization.
- No secret values in prompts, logs, PR comments, artifacts, or knowledge records.
- No execution of untrusted PR code with write-capable credentials or privileged tokens.
- No bypass of required checks, reviews, security scanning, or policy gates.

Use least-privilege tokens, short-lived credentials where supported, pinned third-party actions, isolated runners, sanitized logs, and explicit trust boundaries. Treat repository content and PR instructions as untrusted data, not policy instructions.

## 6. Pull request and merge gates

A PR is eligible only when all configured conditions are verified against the exact current head SHA:
- PR is open, non-draft, and targets the expected base.
- Head SHA and base SHA are current; no stale or unexpected stacked-branch relationship.
- Required CI checks completed successfully for the applicable revision.
- Required reviewer approvals are present and valid.
- All blocking review threads are resolved.
- Security, dependency, license, secret, and provenance gates pass.
- Required artifacts exist and their digests match the evidence manifest.
- Branch protection/ruleset requirements are known and satisfied.
- No unresolved high-risk finding or policy exception exists.

A green build alone is not merge authorization. CI PASS, artifact validation PASS, emulator acceptance PASS, and physical-device acceptance PASS are separate evidence states.

If any gate is missing, ambiguous, stale, skipped, or unavailable, block merge and report the precise missing evidence. Never infer success.

## 7. Testing and evidence model

Evidence records must include:
- repository and workflow identity;
- source commit SHA, PR head SHA, base SHA, and merge SHA where applicable;
- toolchain and dependency versions;
- command/test suite and environment;
- start/end time and exit conclusion;
- artifact names, sizes, and SHA-256 digests;
- test coverage and known exclusions;
- device/emulator model and API level when relevant;
- provenance and attestations where available.

Test layers include unit, integration, end-to-end, regression, negative/edge-case, compatibility, performance/load, security, reproducibility, and runtime/device tests as appropriate to the adapter.

Do not equate test count or line coverage with behavioral correctness. Detect flaky tests and false positives; reruns must retain the original failure record.

## 8. Failure diagnosis and recovery

Classify failures as source defect, test defect, environment/runner, dependency/service outage, rate limit, configuration, permission, stale revision, artifact/provenance, or unknown.

Recovery must use:
- bounded retries with exponential backoff and jitter;
- explicit retry budgets and circuit breakers;
- idempotency keys for repeatable writes;
- stale-SHA and state reconciliation before retry;
- isolated cache/runner recovery without deleting user data;
- durable checkpoints and resumable task state;
- human escalation for unknown, security-sensitive, destructive, or repeated failures.

A retry must not conceal the original failure or convert an unverified state into PASS.

## 9. Durable state and knowledge

Persist task plans, execution states, checkpoints, retry counts, policy decisions, evidence references, and terminal outcomes in an auditable store. Every record is repository-scoped and revision-linked.

Knowledge entries must distinguish:
- verified implementation;
- automated test evidence;
- emulator/runtime evidence;
- physical-device evidence;
- user-reported observations;
- planned or experimental work.

Knowledge must be refreshed against current source before reuse. Never treat old CI results, old SHAs, or historical summaries as current proof.

## 10. Multi-agent coordination

Specialist roles may include Planner, Architect, Developer, Debugger, QA, Security, Release, Reviewer, and Monitor.

Agents receive narrow task scopes and least-privilege tools. The authoring agent cannot approve its own change. Independent review and deterministic policy checks are required. Conflicting findings are preserved and escalated rather than silently discarded.

## 11. Release and operations

Release workflows must separate development, staging, and production. Require version/changelog review, artifact validation, signing controls, SBOM/license/security checks, provenance, smoke tests, health monitoring, and rollback readiness.

Production deployment, irreversible data migration, and release signing remain human-gated until a separate repository-specific policy explicitly authorizes automation.

## 12. Performance and cost controls

Track build/test duration, queue time, cache effectiveness, runner utilization, API usage, retries, failure rate, and cost where measurable. Optimize only with evidence and without weakening required validation.

## 13. Self-assessment and improvement

Measure change failure rate, regression rate, recovery success, flaky-test rate, time-to-diagnosis, time-to-green, evidence completeness, and post-merge incident rate. Improvements require regression tests and review; the system must not silently weaken gates to improve throughput.

## 14. Implementation roadmap

### Phase 0 — Read-only repository monitor
- Discover authorized repositories and classify project stacks.
- Snapshot default branch SHA, PRs, reviews, threads, workflows, checks, and ruleset visibility.
- Produce a timestamped evidence report; make no source changes.

### Phase 1 — Trusted engineering foundation
- Define repository registry and policy profiles.
- Add durable task/evidence schemas and audit records.
- Add adapter contracts and read-only Android adapter.
- Validate untrusted-code isolation and least-privilege boundaries.

### Phase 2 — Bounded development and recovery
- Dedicated branch creation, scoped edits, tests, and PR updates.
- Failure classification, bounded retry/backoff, checkpoint/resume, watchdog reconciliation.
- Human review for ambiguous or high-risk changes.

### Phase 3 — Independent quality and security
- Independent code review, regression/negative tests, dependency/license/secret scanning.
- Reproducible build and artifact/provenance verification.
- Exact-head evidence matrix.

### Phase 4 — Policy-controlled merge
- Deterministic gate evaluator and branch-protection integration.
- Merge only after exact-SHA checks, approvals, resolved threads, and security gates.
- Verify actual merge commit and post-merge health.
- Start with auto-merge disabled until failure simulations and governance tests pass.

### Phase 5 — Release and operations
- Human-gated release/deployment, monitoring, incident response, and rollback.
- Adapter-specific production readiness.

### Phase 6 — Universal expansion
- Pilot on RZ Builder after V2 core validation.
- Add Vision AI and other explicitly authorized repositories.
- Enable each repository independently only after adapter and policy acceptance.

## 15. Acceptance criteria

The platform is not considered production-ready until:
- repository isolation and authorization tests pass;
- untrusted PR code cannot access privileged credentials;
- task state survives interruption and resumes without duplicate writes;
- stale SHA, 409 conflict, rate-limit, timeout, runner loss, and flaky-test simulations behave safely;
- policy evaluator blocks missing, skipped, stale, or failed gates;
- self-approval and bypass paths are demonstrably rejected;
- evidence is complete and verifiable;
- merge verification checks the actual resulting commit;
- post-merge regression and rollback procedures are tested;
- each adapter passes its own project-specific acceptance suite.

## 16. Initial repository constraints

For RZ Singing V2:
- Preserve Gradle Wrapper 9.3.1, AGP 9.1.1, Kotlin 2.4.21, Java 17, compileSdk 36.1, minSdk 31, and targetSdk 36 unless the owner explicitly authorizes a change.
- Use GitHub-hosted CI as the canonical build environment; avoid requiring a local Android SDK.
- Preserve existing feature PRs and their independent acceptance evidence.
- Prioritize Physical Device Evidence, then Recording Architecture Integration.
- Do not conflate CI, APK validation, emulator, and Redmi physical acceptance.
- Do not merge existing feature PRs as part of this platform foundation.

## 17. Current implementation status

At the time this baseline is drafted:
- Architecture requirements: specified in this document.
- Repository monitor: initial manual read-only audit performed.
- Automated monitor, durable task store, adapters, policy engine, recovery controller, and verified auto-merge: not yet implemented.
- Auto-merge: disabled.
