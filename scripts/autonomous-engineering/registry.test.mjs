import test from "node:test";
import assert from "node:assert/strict";
import { validateRegistry, resolveRepository, evaluatePolicy, createTaskCheckpoint } from "./registry.mjs";

const valid = {
  schema_version: 1,
  repositories: [{
    id: "rz-studio-v2", full_name: "Khun19/RZ-Studio-V2", adapter: "android-gradle",
    default_branch: "main", enabled: true, policy_profile: "read-only-phase-1", labels: ["android"]
  }]
};

test("accepts exact registered repository and resolves a defensive copy", () => {
  assert.equal(validateRegistry(valid).valid, true);
  const repo = resolveRepository(valid, "Khun19/RZ-Studio-V2");
  repo.enabled = false;
  assert.equal(valid.repositories[0].enabled, true);
});
test("rejects malformed and duplicate repository identities", () => {
  const bad = structuredClone(valid);
  bad.repositories.push({ ...bad.repositories[0], id: "rz-studio-v2" });
  const result = validateRegistry(bad);
  assert.equal(result.valid, false);
  assert.ok(result.errors.some(error => error.includes("duplicated")));
});
test("rejects unknown properties, adapters, profiles, and duplicate labels", () => {
  for (const mutate of [
    r => { r.extra = true; },
    r => { r.adapter = "unknown-adapter"; },
    r => { r.policy_profile = "admin"; },
    r => { r.labels = ["android", "android"]; }
  ]) {
    const bad = structuredClone(valid); mutate(bad.repositories[0]);
    assert.equal(validateRegistry(bad).valid, false);
  }
});
test("rejects wildcard-like repository names", () => {
  const bad = structuredClone(valid); bad.repositories[0].full_name = "*/all";
  assert.ok(validateRegistry(bad).errors.some(error => error.includes("exact owner/name")));
});
test("disabled repositories cannot be resolved or authorized", () => {
  const disabled = structuredClone(valid); disabled.repositories[0].enabled = false;
  assert.throws(() => resolveRepository(disabled, "rz-studio-v2"), /disabled/);
  assert.deepEqual(evaluatePolicy({ registry: disabled, repository: "rz-studio-v2", action: "checks.read" }),
    { allowed: false, reason: "repository_disabled" });
});
test("policy allows registered repositories only and enforces registered profile", () => {
  assert.deepEqual(evaluatePolicy({ registry: valid, repository: "Khun19/RZ-Studio-V2", action: "checks.read" }),
    { allowed: true, reason: "registered_repository_read_only_allowlist" });
  assert.equal(evaluatePolicy({ registry: valid, repository: "Someone/Unknown", action: "checks.read" }).allowed, false);
  assert.equal(evaluatePolicy({ registry: valid, repository: "Khun19/RZ-Studio-V2", action: "checks.read", policyProfile: "admin" }).allowed, false);
});
test("denies every write action and unknown action by default", () => {
  for (const action of ["branch.create", "files.write", "pull_request.create", "pull_request.comment",
    "pull_request.approve", "workflow.rerun", "settings.write", "merge.execute",
    "release.publish", "deployment.execute", "shell.execute"]) {
    assert.equal(evaluatePolicy({ registry: valid, repository: "rz-studio-v2", action }).allowed, false, action);
  }
});
test("fails closed for missing registry or repository", () => {
  assert.equal(evaluatePolicy({ action: "checks.read" }).allowed, false);
  assert.equal(evaluatePolicy({ registry: valid, action: "checks.read" }).allowed, false);
});
test("creates validated durable task checkpoints with evidence references", () => {
  const checkpoint = createTaskCheckpoint({ taskId: "task-001", repository: "Khun19/RZ-Studio-V2",
    phase: "verify", status: "passed", evidence: [{ kind: "workflow_run", reference: "49043284138" }] });
  assert.equal(checkpoint.schema_version, 1);
  assert.equal(checkpoint.evidence[0].reference, "49043284138");
  assert.throws(() => createTaskCheckpoint({ taskId: "task-002", repository: "Khun19/RZ-Studio-V2",
    phase: "verify", status: "passed", evidence: [{}] }), /evidence item/);
});
