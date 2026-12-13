/**
 * Project adapters are deterministic, side-effect-free inspectors.
 * They receive repository metadata and an already-collected file inventory;
 * they never execute shell commands or call GitHub APIs.
 */
export function validateAdapter(adapter) {
  const required = ["id", "version", "detect", "inspect"];
  const missing = required.filter(key => {
    if (key === "id" || key === "version") return typeof adapter?.[key] !== "string" || !adapter[key].trim();
    return typeof adapter?.[key] !== "function";
  });
  if (missing.length) throw new Error(`Adapter contract missing: ${missing.join(", ")}`);
  return true;
}

export function selectAdapter(adapters, repository, fileInventory) {
  const matches = [];
  for (const adapter of adapters) {
    validateAdapter(adapter);
    if (adapter.detect({ repository, fileInventory }) === true) matches.push(adapter);
  }
  if (matches.length !== 1) {
    throw new Error(matches.length ? "Multiple project adapters matched" : "No project adapter matched");
  }
  return matches[0];
}
