# Autonomous Engineering Platform — Phase 2

## Scope

Phase 2 introduces a project-adapter contract and a deterministic, evidence-gated task planner. The implementation remains proposal-only and does not execute commands or mutate GitHub repositories.

## Project adapter interface

Every adapter provides:
- `id` and `version`.
- `detect({ repository, fileInventory })`: deterministic project-type detection.
- `inspect({ repository, fileInventory })`: structured observations and explicit limitations.

The initial `android-gradle` adapter detects Gradle/Android file-path signals and reports only what the supplied inventory proves. It does not parse build scripts, execute Gradle, inspect remote CI, or infer APK/device acceptance.

## Task planner

The planner:
- Requires explicit registered repository metadata and a valid adapter report.
- Requires the read-only `plan.create` policy decision.
- Normalizes and sorts requirements for deterministic output.
- Produces a dependency graph with evidence expectations.
- Rejects duplicate task IDs, unknown dependencies, self-dependencies, invalid phases, and cycles.
- Labels all output `proposal_only` and sets `execution_enabled: false`.

## Safety invariants

- No shell/terminal execution.
- No GitHub write API, branch creation, file modification, PR creation/comment/approval, workflow rerun, settings mutation, merge, release, or deployment.
- No adapter can be selected unless exactly one adapter matches.
- Unknown policy profiles and unallowlisted actions fail closed.
- Proposed tasks do not count as completed work; evidence must be collected independently.

## Acceptance gates

- Adapter contract validation passes.
- Android Gradle detection uses exact inventory signals.
- Adapter output includes confidence and limitations.
- Planner output is deterministic for identical inputs.
- Dependency graph validation rejects cycles and missing dependencies.
- All proposals remain non-executable.
- Node tests and the repository's Android build pass on the exact PR head.

## Deferred

Read/write workspace execution, automated code generation, PR creation, multi-agent execution, external durable task storage, merge controller, release automation, and onboarding RZ Builder/Vision AI remain deferred.
