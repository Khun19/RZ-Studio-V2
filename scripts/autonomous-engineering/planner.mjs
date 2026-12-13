import { evaluatePolicy } from "./registry.mjs";

const PHASES = new Set(["observe", "plan", "implement", "verify", "review", "release"]);
function stableId(value) {
  return value.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 48) || "task";
}

export function validateTaskGraph(tasks) {
  if (!Array.isArray(tasks)) throw new Error("tasks must be an array");
  const byId = new Map();
  for (const task of tasks) {
    if (!task || typeof task.id !== "string" || !task.id.trim()) throw new Error("task id is required");
    if (byId.has(task.id)) throw new Error(`duplicate task id: ${task.id}`);
    if (!PHASES.has(task.phase)) throw new Error(`invalid phase for task ${task.id}`);
    if (!Array.isArray(task.depends_on) || new Set(task.depends_on).size !== task.depends_on.length) {
      throw new Error(`depends_on must be a unique array for ${task.id}`);
    }
    byId.set(task.id, task);
  }
  for (const task of tasks) {
    for (const dependency of task.depends_on) {
      if (!byId.has(dependency)) throw new Error(`unknown dependency ${dependency} for ${task.id}`);
      if (dependency === task.id) throw new Error(`task cannot depend on itself: ${task.id}`);
    }
  }
  const visiting = new Set(), visited = new Set();
  function visit(id) {
    if (visiting.has(id)) throw new Error("task dependency cycle detected");
    if (visited.has(id)) return;
    visiting.add(id);
    for (const dependency of byId.get(id).depends_on) visit(dependency);
    visiting.delete(id); visited.add(id);
  }
  for (const id of byId.keys()) visit(id);
  return { valid: true, task_count: tasks.length };
}

export function createTaskPlan({ registry, repository, adapterReport, policyProfile, requirements = [] } = {}) {
  if (!registry || !repository || typeof repository.full_name !== "string") {
    throw new Error("validated registry and registered repository metadata are required");
  }
  if (!adapterReport || typeof adapterReport.project_type !== "string") throw new Error("adapter report is required");
  if (!Array.isArray(requirements) || requirements.some(item => typeof item !== "string" || !item.trim())) {
    throw new Error("requirements must be non-empty strings");
  }
  const policy = evaluatePolicy({ registry, repository: repository.full_name, action: "plan.create", policyProfile });
  if (!policy.allowed) throw new Error(`planning denied: ${policy.reason}`);

  const tasks = [{
    id: "inspect-project-evidence", title: "Collect and inspect project evidence",
    phase: "observe", action: "files.read", status: "proposed", depends_on: [],
    acceptance_evidence: ["repository_file_inventory", "adapter_inspection_report"]
  }];
  const sortedRequirements = [...new Set(requirements.map(value => value.trim()))].sort();
  const usedIds = new Set(["inspect-project-evidence", "review-plan-and-gates"]);
  for (const requirement of sortedRequirements) {
    const base = `requirement-${stableId(requirement)}`;
    let id = base, suffix = 2;
    while (usedIds.has(id)) id = `${base}-${suffix++}`;
    usedIds.add(id);
    tasks.push({
      id, title: requirement, phase: "plan", action: "plan.create", status: "proposed",
      depends_on: ["inspect-project-evidence"],
      acceptance_evidence: ["requirement_review", "linked_test_or_validation_evidence"]
    });
  }
  tasks.push({
    id: "review-plan-and-gates",
    title: "Review task dependencies, policy gates, and required evidence",
    phase: "review", action: "plan.create", status: "proposed",
    depends_on: tasks.filter(task => task.id !== "inspect-project-evidence").map(task => task.id)
      .concat("inspect-project-evidence"),
    acceptance_evidence: ["human_review_record", "policy_evaluation"]
  });
  validateTaskGraph(tasks);
  return {
    schema_version: 1, mode: "proposal_only", repository: repository.full_name,
    project_type: adapterReport.project_type, policy_profile: policyProfile ?? "read-only-phase-1",
    policy_decision: policy, tasks, execution_enabled: false,
    limitations: [
      "The planner creates proposals only; it does not execute tasks or modify repositories.",
      "Implementation, workflow reruns, approvals, merges, releases, and deployments remain denied.",
      "A proposed task is not evidence of completion or acceptance."
    ]
  };
}
