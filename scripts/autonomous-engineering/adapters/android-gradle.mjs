import { validateAdapter } from "./contract.mjs";

const FILES = new Set([
  "settings.gradle", "settings.gradle.kts",
  "build.gradle", "build.gradle.kts",
  "gradlew", "gradle/wrapper/gradle-wrapper.properties",
  "app/build.gradle", "app/build.gradle.kts",
  "app/src/main/AndroidManifest.xml"
]);

export const androidGradleAdapter = {
  id: "android-gradle",
  version: "1.0.0",
  detect({ fileInventory = [] } = {}) {
    const paths = new Set(fileInventory.filter(item => typeof item === "string"));
    const hasGradle = [...paths].some(path => FILES.has(path) &&
      (path.startsWith("settings.gradle") || path.startsWith("build.gradle") || path === "gradlew"));
    const hasAndroidSignal = paths.has("app/src/main/AndroidManifest.xml") ||
      [...paths].some(path => /^app\/build\.gradle(\.kts)?$/.test(path));
    return hasGradle && hasAndroidSignal;
  },
  inspect({ repository, fileInventory = [] } = {}) {
    validateAdapter(this);
    const paths = [...new Set(fileInventory.filter(item => typeof item === "string"))].sort();
    const hasWrapper = paths.includes("gradlew") &&
      paths.includes("gradle/wrapper/gradle-wrapper.properties");
    const hasManifest = paths.includes("app/src/main/AndroidManifest.xml");
    return {
      adapter: this.id,
      adapter_version: this.version,
      repository: repository?.full_name ?? null,
      project_type: "android-gradle",
      confidence: hasManifest && hasWrapper ? "high" : "medium",
      signals: {
        gradle_wrapper: hasWrapper,
        android_manifest: hasManifest,
        settings_file: paths.some(path => /^settings\.gradle(\.kts)?$/.test(path)),
        app_gradle_file: paths.some(path => /^app\/build\.gradle(\.kts)?$/.test(path))
      },
      observed_files: paths.filter(path => FILES.has(path)),
      limitations: [
        "Inspection uses file paths only; it does not parse build scripts or execute Gradle.",
        "SDK, dependency, test, signing, and device acceptance states require separate evidence."
      ]
    };
  }
};
