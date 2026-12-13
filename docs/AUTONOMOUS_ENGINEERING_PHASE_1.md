# Autonomous Engineering Platform — Phase 1

## Scope

Phase 1 adds the deterministic foundation needed to operate across multiple explicitly registered repositories. It does not add GitHub write access or autonomous code changes.

## Components

- `config/autonomous-engineering/registry.schema.json`: versioned registry contract.
- `config/autonomous-engineering/repositories.json`: initial registry containing only `Khun19/RZ-Studio-V2`.
- `scripts/autonomous-engineering/registry.mjs`: runtime validation, exact repository resolution, fail-closed action policy, and durable task checkpoint construction.
- `scripts/autonomous-engineering/registry.test.mjs`: Node built-in tests for valid/invalid identities, duplicate detection, disabled repositories, policy denials, and checkpoint evidence.

## Safety invariants

1. A repository must be explicitly registered by exact `owner/name`; wildcard and implicit repository discovery are rejected.
2. Unknown adapters, policy profiles, and actions fail closed.
3. Phase 1 allows observation and planning actions only.
4. Branch creation, file writes, PR creation/comments/approval, workflow reruns, settings changes, merges, releases, and deployments are denied.
5. Repository resolution returns a defensive copy; caller mutation cannot alter registry input.
6. Task checkpoints store evidence references, not claims that an acceptance gate passed.
7. No token with write permissions is required by this module.

## Acceptance gates

- Registry schema and runtime validation agree on required identity fields.
- Duplicate IDs and repository names are rejected.
- Disabled repositories cannot be resolved.
- Read-only allowlist actions pass; all write and unknown actions fail.
- Checkpoint construction rejects malformed evidence.
- Node unit tests pass on the exact PR head.
- Android build remains independently required because this repository is the initial proving target.

## Deferred

Project adapter execution, task planner orchestration, durable external storage, multi-agent execution, write-capable GitHub actions, merge controller, release automation, and multi-repository onboarding are deferred. No capability in this phase should be described as autonomous implementation or auto-merge.
