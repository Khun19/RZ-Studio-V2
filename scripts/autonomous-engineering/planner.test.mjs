import test from "node:test";
import assert from "node:assert/strict";
import { androidGradleAdapter } from "./adapters/android-gradle.mjs";
import { detectProjectAdapter } from "./adapters/index.mjs";
import { validateAdapter, selectAdapter } from "./adapters/contract.mjs";
import { createTaskPlan, validateTaskGraph } from "./planner.mjs";

const repository = { full_name: "Khun19/RZ-Studio-V2" };
const registry = { schema_version: 1, repositories: [{
  id: "rz-studio-v2", full_name: repository.full_name, adapter: "android-gradle",
  default_branch: "main", enabled: true, policy_profile: "read-only-phase-1"
}] };
const inventory = ["settings.gradle.kts", "gradlew", "gradle/wrapper/gradle-wrapper.properties",
  "app/build.gradle.kts", "app/src/main/AndroidManifest.xml"];

test("validates adapter contract and detects Android Gradle projects", () => {
  assert.equal(validateAdapter(androidGradleAdapter), true);
  assert.equal(detectProjectAdapter(repository, inventory).id, "android-gradle");
});
test("Android adapter reports observable signals without execution claims", () => {
  const report = androidGradleAdapter.inspect({ repository, fileInventory: inventory });
  assert.equal(report.project_type, "android-gradle");
  assert.equal(report.confidence, "high");
  assert.equal(report.signals.gradle_wrapper, true);
  assert.ok(report.limitations.some(item => item.includes("does not parse")));
});
test("adapter selection rejects no-match and ambiguous-match cases", () => {
  assert.throws(() => selectAdapter([androidGradleAdapter], repository, ["README.md"]), /No project adapter/);
  assert.throws(() => selectAdapter([androidGradleAdapter, { ...androidGradleAdapter, id: "android-gradle-copy" }],
    repository, inventory), /Multiple project adapters/);
});
test("planner creates deterministic proposal-only tasks with evidence gates", () => {
  const input = { registry, repository, adapterReport: { project_type: "android-gradle" },
    requirements: ["Run unit tests", "Verify APK SHA256", "Run unit tests"] };
  const first = createTaskPlan(input), second = createTaskPlan(input);
  assert.deepEqual(first, second);
  assert.equal(first.mode, "proposal_only");
  assert.equal(first.execution_enabled, false);
  assert.equal(first.tasks.length, 4);
  assert.equal(validateTaskGraph(first.tasks).valid, true);
});
test("planner rejects unregistered repos, unknown profiles, and malformed requirements", () => {
  assert.throws(() => createTaskPlan({ registry, repository: { full_name: "Other/Repo" },
    adapterReport: { project_type: "android-gradle" } }), /planning denied/);
  assert.throws(() => createTaskPlan({ registry, repository, adapterReport: { project_type: "android-gradle" },
    policyProfile: "unrestricted" }), /planning denied/);
  assert.throws(() => createTaskPlan({ registry, repository, adapterReport: { project_type: "android-gradle" },
    requirements: [""] }), /requirements/);
});
test("planner disambiguates normalized requirement IDs deterministically", () => {
  const plan = createTaskPlan({ registry, repository, adapterReport: { project_type: "android-gradle" },
    requirements: ["A+B", "A B"] });
  const ids = plan.tasks.map(task => task.id);
  assert.equal(new Set(ids).size, ids.length);
});
test("task graph rejects duplicate dependencies, missing dependencies, and cycles", () => {
  assert.throws(() => validateTaskGraph([{ id: "a", phase: "plan", depends_on: ["a"] }]), /self/);
  assert.throws(() => validateTaskGraph([{ id: "a", phase: "plan", depends_on: ["missing"] }]), /unknown dependency/);
  assert.throws(() => validateTaskGraph([{ id: "a", phase: "plan", depends_on: ["b"] },
    { id: "b", phase: "plan", depends_on: ["a"] }]), /cycle/);
  assert.throws(() => validateTaskGraph([{ id: "a", phase: "plan", depends_on: ["b", "b"] },
    { id: "b", phase: "plan", depends_on: [] }]), /unique array/);
});
