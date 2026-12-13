#!/usr/bin/env node
/**
 * Read-only repository monitor. Never writes to GitHub.
 * Requires a read-only GITHUB_TOKEN and GITHUB_REPOSITORY.
 */
import { writeFile } from "node:fs/promises";

const API = (process.env.GITHUB_API_URL || "https://api.github.com").replace(/\/$/, "");
const REPO = process.env.GITHUB_REPOSITORY;

async function api(path, options = {}) {
  const token = process.env.GITHUB_TOKEN;
  if (!token) throw new Error("GITHUB_TOKEN is required");
  const response = await fetch(`${API}${path}`, {
    ...options,
    headers: {
      Accept: "application/vnd.github+json",
      Authorization: `Bearer ${token}`,
      "X-GitHub-Api-Version": "2022-11-28",
      ...(options.headers || {}),
    },
  });
  const text = await response.text();
  let data;
  try { data = text ? JSON.parse(text) : {}; } catch { data = { raw: text.slice(0, 500) }; }
  if (!response.ok) {
    const error = new Error(data.message || `GitHub API returned ${response.status}`);
    error.status = response.status;
    throw error;
  }
  return data;
}

async function pages(path, maxPages = 5) {
  const all = [];
  for (let page = 1; page <= maxPages; page += 1) {
    const separator = path.includes("?") ? "&" : "?";
    const data = await api(`${path}${separator}per_page=100&page=${page}`);
    if (!Array.isArray(data)) throw new Error(`Expected an array from ${path}`);
    all.push(...data);
    if (data.length < 100) break;
  }
  return all;
}

function accessState(error) {
  if (error?.status === 404) return "not_configured_or_not_visible";
  if (error?.status === 403) return "forbidden_or_insufficient_permission";
  return "unavailable";
}

export async function buildReport({ repo = REPO, now = new Date().toISOString() } = {}) {
  if (!repo || !/^[^/]+\/[^/]+$/.test(repo)) throw new Error("GITHUB_REPOSITORY must be owner/name");

  const [metadata, pulls, workflowRuns] = await Promise.all([
    api(`/repos/${repo}`),
    pages(`/repos/${repo}/pulls?state=open&sort=updated&direction=desc`, 2),
    api(`/repos/${repo}/actions/runs?per_page=30`),
  ]);

  const selectedPulls = pulls.slice(0, 30);
  const pullDetails = await Promise.all(selectedPulls.map(async (pull) => {
    const [reviews, checks] = await Promise.all([
      pages(`/repos/${repo}/pulls/${pull.number}/reviews`, 2)
        .then(items => ({ state: "available", items }))
        .catch(error => ({ state: accessState(error), error: error.message })),
      api(`/repos/${repo}/commits/${pull.head.sha}/check-runs?per_page=100`)
        .then(data => ({ state: "available", items: data.check_runs || [] }))
        .catch(error => ({ state: accessState(error), error: error.message })),
    ]);

    const latestReviews = new Map();
    for (const review of reviews.items || []) {
      if (review.user?.login && review.state !== "PENDING" && review.state !== "COMMENTED") {
        latestReviews.set(review.user.login, review.state);
      }
    }
    const checksItems = checks.items || [];
    return {
      number: pull.number,
      title: pull.title,
      url: pull.html_url,
      draft: pull.draft,
      head: { ref: pull.head.ref, sha: pull.head.sha },
      base: { ref: pull.base.ref, sha: pull.base.sha },
      updated_at: pull.updated_at,
      mergeable: pull.mergeable,
      mergeable_state: pull.mergeable_state,
      review_state_by_user: Object.fromEntries(latestReviews),
      reviews_access: reviews.state,
      checks_access: checks.state,
      checks: checksItems.map(check => ({
        name: check.name,
        status: check.status,
        conclusion: check.conclusion,
        head_sha: check.head_sha,
        html_url: check.html_url,
      })),
      unresolved_review_threads: "not_checked_by_rest_monitor",
    };
  }));

  let branchProtection;
  try {
    const protection = await api(`/repos/${repo}/branches/${encodeURIComponent(metadata.default_branch)}/protection`);
    branchProtection = {
      state: "available",
      required_status_checks: protection.required_status_checks?.contexts || [],
      required_approving_review_count: protection.required_pull_request_reviews?.required_approving_review_count ?? null,
      enforce_admins: protection.enforce_admins?.enabled ?? null,
      restrictions_configured: Boolean(protection.restrictions),
    };
  } catch (error) {
    branchProtection = { state: accessState(error), detail: error.message };
  }

  return {
    schema_version: 1,
    generated_at: now,
    mode: "read_only",
    repository: {
      full_name: metadata.full_name,
      private: metadata.private,
      default_branch: metadata.default_branch,
      visibility: metadata.visibility,
      html_url: metadata.html_url,
      pushed_at: metadata.pushed_at,
    },
    summary: {
      open_pull_requests_seen: pulls.length,
      pull_requests_detailed: pullDetails.length,
      workflow_runs_seen: workflowRuns.workflow_runs?.length || 0,
      merge_authorization: "not_evaluated_auto_merge_disabled",
    },
    branch_protection: branchProtection,
    pull_requests: pullDetails,
    recent_workflow_runs: (workflowRuns.workflow_runs || []).map(run => ({
      id: run.id,
      name: run.name,
      event: run.event,
      status: run.status,
      conclusion: run.conclusion,
      head_sha: run.head_sha,
      html_url: run.html_url,
      created_at: run.created_at,
      updated_at: run.updated_at,
    })),
    limitations: [
      "This monitor is read-only and does not approve, modify, rerun, or merge pull requests.",
      "REST review summaries do not establish whether every review thread is resolved.",
      "Branch protection may be hidden by token permissions; inaccessible is not equivalent to no protection.",
      "Only the most recently updated 30 open pull requests are expanded.",
      "Workflow run history is limited to the latest 30 runs.",
      "A successful check is not equivalent to APK, emulator, physical-device, release, or production acceptance.",
    ],
  };
}

async function main() {
  const report = await buildReport();
  const output = process.env.MONITOR_OUTPUT || "autonomous-monitor-report.json";
  await writeFile(output, `${JSON.stringify(report, null, 2)}\n`, { mode: 0o600 });
  console.log(JSON.stringify({
    repository: report.repository.full_name,
    generated_at: report.generated_at,
    open_pull_requests_seen: report.summary.open_pull_requests_seen,
    workflow_runs_seen: report.summary.workflow_runs_seen,
    branch_protection: report.branch_protection.state,
    output,
    mode: report.mode,
  }, null, 2));
}

if (import.meta.url === `file://${process.argv[1]}`) {
  main().catch(error => {
    console.error(`Repository monitor failed: ${error.message}`);
    process.exitCode = 1;
  });
}
