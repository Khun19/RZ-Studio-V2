import test from "node:test";
import assert from "node:assert/strict";
import { buildReport } from "./monitor.mjs";

test("builds a read-only report and records inaccessible branch protection", async (t) => {
  const originalFetch = globalThis.fetch;
  const originalToken = process.env.GITHUB_TOKEN;
  process.env.GITHUB_TOKEN = "test-read-only-token";
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(String(url));
    const path = new URL(url).pathname;
    let payload;
    if (path === "/repos/acme/demo") {
      payload = { full_name: "acme/demo", private: false, default_branch: "main", visibility: "public", html_url: "https://github.com/acme/demo", pushed_at: "2026-01-01T00:00:00Z" };
    } else if (path === "/repos/acme/demo/pulls") {
      payload = [{ number: 7, title: "sample", html_url: "https://github.com/acme/demo/pull/7", draft: true, updated_at: "2026-01-01T00:00:00Z", mergeable: null, mergeable_state: "unknown", head: { ref: "feature", sha: "abc123" }, base: { ref: "main", sha: "def456" } }];
    } else if (path === "/repos/acme/demo/actions/runs") {
      payload = { workflow_runs: [{ id: 2, name: "CI", event: "pull_request", status: "completed", conclusion: "success", head_sha: "abc123" }] };
    } else if (path === "/repos/acme/demo/pulls/7/reviews") {
      payload = [{ user: { login: "reviewer" }, state: "APPROVED" }];
    } else if (path === "/repos/acme/demo/commits/abc123/check-runs") {
      payload = { check_runs: [{ name: "build", status: "completed", conclusion: "success", head_sha: "abc123" }] };
    } else if (path === "/repos/acme/demo/branches/main/protection") {
      return new Response(JSON.stringify({ message: "Not Found" }), { status: 404 });
    } else {
      throw new Error(`Unexpected request: ${path}`);
    }
    return new Response(JSON.stringify(payload), { status: 200, headers: { "content-type": "application/json" } });
  };
  t.after(() => {
    globalThis.fetch = originalFetch;
    if (originalToken === undefined) delete process.env.GITHUB_TOKEN;
    else process.env.GITHUB_TOKEN = originalToken;
  });

  const report = await buildReport({ repo: "acme/demo", now: "2026-01-02T00:00:00.000Z" });
  assert.equal(report.mode, "read_only");
  assert.equal(report.repository.default_branch, "main");
  assert.equal(report.pull_requests[0].head.sha, "abc123");
  assert.equal(report.pull_requests[0].checks[0].conclusion, "success");
  assert.equal(report.pull_requests[0].review_state_by_user.reviewer, "APPROVED");
  assert.equal(report.branch_protection.state, "not_configured_or_not_visible");
  assert.equal(report.summary.merge_authorization, "not_evaluated_auto_merge_disabled");
  assert.equal(calls.some(url => /\/merges|\/reviews\/\d+/.test(url)), false);
});

test("rejects invalid repository identifiers", async () => {
  process.env.GITHUB_TOKEN = "test-token";
  await assert.rejects(() => buildReport({ repo: "not-a-repo" }), /owner\/name/);
});
