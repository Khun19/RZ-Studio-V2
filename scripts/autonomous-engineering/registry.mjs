/**
 * Deterministic repository registry and fail-closed action policy.
 * Phase 1 deliberately supports observation/planning only.
 */
const REPO_NAME = /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/;
const ID = /^[a-z0-9][a-z0-9-]{1,62}$/;
const REPO_KEYS = new Set(["id", "full_name", "adapter", "default_branch", "enabled", "policy_profile", "labels"]);

export const READ_ONLY_ACTIONS = new Set([
  "repository.read", "pull_requests.read", "checks.read",
  "workflow_runs.read", "files.read", "evidence.read", "plan.create"
]);
export const WRITE_ACTIONS = new Set([
  "branch.create", "files.write", "pull_request.create", "pull_request.comment",
  "pull_request.approve", "workflow.rerun", "settings.write",
  "merge.execute", "release.publish", "deployment.execute"
]);

export function validateRegistry(registry, { knownAdapters = ["android-gradle"] } = {}) {
  const errors = [];
  if (!registry || typeof registry !== "object" || Array.isArray(registry)) {
    return { valid: false, errors: ["registry must be an object"] };
  }
  if (Object.keys(registry).some(key => !["schema_version", "repositories"].includes(key))) {
    errors.push("registry contains unknown properties");
  }
  if (registry.schema_version !== 1) errors.push("schema_version must equal 1");
  if (!Array.isArray(registry.repositories)) errors.push("repositories must be an array");
  if (errors.length) return { valid: false, errors };

  const ids = new Set();
  const names = new Set();
  for (const [index, repo] of registry.repositories.entries()) {
    const prefix = `repositories[${index}]`;
    if (!repo || typeof repo !== "object" || Array.isArray(repo)) {
      errors.push(`${prefix} must be an object`);
      continue;
    }
    if (Object.keys(repo).some(key => !REPO_KEYS.has(key))) errors.push(`${prefix} contains unknown properties`);
    if (typeof repo.id !== "string" || !ID.test(repo.id)) errors.push(`${prefix}.id is invalid`);
    else if (ids.has(repo.id)) errors.push(`${prefix}.id is duplicated`);
    else ids.add(repo.id);

    if (typeof repo.full_name !== "string" || !REPO_NAME.test(repo.full_name)) {
      errors.push(`${prefix}.full_name must be an exact owner/name`);
    } else if (names.has(repo.full_name.toLowerCase())) {
      errors.push(`${prefix}.full_name is duplicated`);
    } else names.add(repo.full_name.toLowerCase());

    if (typeof repo.adapter !== "string" || !knownAdapters.includes(repo.adapter)) errors.push(`${prefix}.adapter is not registered`);
    if (typeof repo.default_branch !== "string" || !repo.default_branch.trim()) errors.push(`${prefix}.default_branch is required`);
    if (typeof repo.enabled !== "boolean") errors.push(`${prefix}.enabled must be boolean`);
    if (repo.policy_profile !== "read-only-phase-1") errors.push(`${prefix}.policy_profile is unknown`);
    if (repo.labels !== undefined &&
        (!Array.isArray(repo.labels) || repo.labels.some(label => typeof label !== "string") ||
         new Set(repo.labels).size !== repo.labels.length)) {
      errors.push(`${prefix}.labels must be unique strings`);
    }
  }
  return { valid: errors.length === 0, errors };
}

export function resolveRepository(registry, identifier) {
  const result = validateRegistry(registry);
  if (!result.valid) throw new Error(`Invalid repository registry: ${result.errors.join("; ")}`);
  const matches = registry.repositories.filter(repo =>
    repo.id === identifier || repo.full_name.toLowerCase() === String(identifier).toLowerCase()
  );
  if (matches.length !== 1) throw new Error(matches.length ? "Repository identifier is ambiguous" : "Repository is not registered");
  if (!matches[0].enabled) throw new Error("Repository is disabled");
  return structuredClone(matches[0]);
}

export function evaluatePolicy({ registry, repository, action, policyProfile } = {}) {
  let registered;
  try {
    registered = resolveRepository(registry, repository);
  } catch (error) {
    const message = error instanceof Error ? error.message : "repository resolution failed";
    return { allowed: false, reason: message === "Repository is disabled" ? "repository_disabled" : "repository_not_registered" };
  }
  if (policyProfile !== undefined && policyProfile !== registered.policy_profile) {
    return { allowed: false, reason: "policy_profile_mismatch" };
  }
  if (WRITE_ACTIONS.has(action)) return { allowed: false, reason: "write_actions_disabled_in_phase_1" };
  if (!READ_ONLY_ACTIONS.has(action)) return { allowed: false, reason: "action_not_allowlisted" };
  return { allowed: true, reason: "registered_repository_read_only_allowlist" };
}

export function createTaskCheckpoint({ taskId, repository, phase, status, evidence = [] } = {}) {
  if (typeof taskId !== "string" || !taskId.trim()) throw new Error("taskId is required");
  if (typeof repository !== "string" || !REPO_NAME.test(repository)) throw new Error("repository must be owner/name");
  if (!["observe", "plan", "implement", "verify", "review", "release"].includes(phase)) throw new Error("phase is invalid");
  if (!["pending", "running", "blocked", "passed", "failed"].includes(status)) throw new Error("status is invalid");
  if (!Array.isArray(evidence)) throw new Error("evidence must be an array");
  return {
    schema_version: 1, task_id: taskId, repository, phase, status,
    evidence: evidence.map(item => {
      if (!item || typeof item !== "object" || typeof item.kind !== "string" ||
          typeof item.reference !== "string" || !item.reference.trim()) {
        throw new Error("each evidence item requires kind and reference");
      }
      return { kind: item.kind, reference: item.reference, observed_at: item.observed_at ?? null };
    })
  };
}
