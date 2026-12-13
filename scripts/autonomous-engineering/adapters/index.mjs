import { androidGradleAdapter } from "./android-gradle.mjs";
import { selectAdapter, validateAdapter } from "./contract.mjs";

export const projectAdapters = [androidGradleAdapter];
for (const adapter of projectAdapters) validateAdapter(adapter);

export function detectProjectAdapter(repository, fileInventory) {
  return selectAdapter(projectAdapters, repository, fileInventory);
}
