// v4.9.37: tests the OpenAI billing classification used by the iPhone and Windows key test.
const fs = require("fs");
const path = require("path");
const html = fs.readFileSync(path.join(__dirname, "..", "iphone", "index.html"), "utf8");
const start = html.indexOf("const OAI_HINT");
const end = html.indexOf("let oaiLastResult");
if (start < 0 || end < 0) { console.error("billing helpers not found"); process.exit(1); }
const src = html.slice(start, end) + "\nmodule.exports = { oaiClassify, oaiIsNoCredit, oaiLast4, oaiCleanHeader, oaiReportLines };";
const m = { exports: {} };
new Function("module", src)(m);
const B = m.exports;
let fails = 0, n = 0;
function eq(name, a, b) { n++; if (a !== b) { fails++; console.error("FAIL", name, JSON.stringify(a), "!=", JSON.stringify(b)); } }
function ok(name, c) { n++; if (!c) { fails++; console.error("FAIL", name); } }
const QUOTA = JSON.stringify({ error: { message: "You have no credits remaining. Add credits to continue using the API.", type: "insufficient_quota", code: "insufficient_quota" } });
const RATE = JSON.stringify({ error: { message: "Rate limit reached", code: "rate_limit_exceeded" } });
const KEY = "sk-proj-SYNTHETIC-abcd";

let r = B.oaiClassify(200, "{}", "user-abc", "proj_1", KEY);
eq("ok state", r.state, "WORKING");
let lines = B.oaiReportLines(r, true).join("\n");
ok("ok org", lines.includes("Bills to organization: user-abc"));
ok("ok project", lines.includes("Project: proj_1"));
ok("ok last4", lines.includes("Key ending \u2026abcd"));
ok("no full key", !lines.includes(KEY));

r = B.oaiClassify(429, QUOTA, "personal", "", KEY);
eq("quota state", r.state, "NO_CREDIT");
eq("quota headline", r.headline, "NO CREDIT ON THIS ACCOUNT");
ok("quota explain", r.explain === "This key belongs to an OpenAI account with $0. Add credit to THAT account, or paste a key from the account you funded.");
ok("quota not connected", !r.headline.includes("CONNECTED") && !r.ok);

r = B.oaiClassify(429, RATE, "", "", KEY);
eq("rate state", r.state, "RATE_LIMITED");
eq("rate headline", r.headline, "RATE LIMITED, try again in a minute");

r = B.oaiClassify(401, "{}", "", "", KEY);
eq("401 state", r.state, "KEY_REJECTED");
eq("401 headline", r.headline, "KEY REJECTED");

r = B.oaiClassify(503, JSON.stringify({ error: { message: "overloaded" } }), "", "", KEY);
eq("other state", r.state, "OTHER");
ok("other reason", r.explain.includes("overloaded") && r.headline.includes("503"));

r = B.oaiClassify(429, QUOTA, "", "", KEY);
lines = B.oaiReportLines(r, false).join("\n");
ok("hidden headers note", lines.includes("cannot read which OpenAI organization"));
ok("hint", lines.includes("Each device keeps its own key. Test on every device; the one that says NO CREDIT needs a key from the account you funded."));
ok("no fake org", !lines.includes("Bills to organization"));
eq("clean header", B.oaiCleanHeader("  org-x\n"), "org-x");
eq("clean null", B.oaiCleanHeader(null), "");

if (fails) { console.error(fails + " of " + n + " failed"); process.exit(1); }
console.log("billing JS tests passed: " + n);
