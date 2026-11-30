// saturn-code — built-in extension for Saturn's coding mode (loaded only for chats in coding mode).
// Gives pi the working habits that make coding agents reliable, in a form Saturn's app can show:
//  - todo_write: a visible task list for multi-step work (Saturn pins it above the message box);
//  - plan mode (/plan): read-only exploration, then a plan you approve before anything changes;
//  - protected files: no edits to secrets, .git internals or installed packages;
//  - checkpoints: a git snapshot before each prompt, offered back when you branch the chat from earlier.
// Ideas from pi's example extensions (plan-mode, todo, protected-paths, git-checkpoint; MIT).
import { Type } from "typebox";

// ---- plan mode: what counts as changing something
const CHANGES = [
  /\brm\b/, /\brmdir\b/, /\bmv\b/, /\bcp\b/, /\bmkdir\b/, /\btouch\b/, /\bchmod\b/, /\bln\b/, /\btee\b/,
  /\btruncate\b/, /\bdd\b/, /(^|[^<2&])>(?!&)/, />>/, /\bsed\b[^|]*\s-i/, /\bperl\b[^|]*\s-i/,
  /\b(npm|pnpm|yarn|bun)\s+(i|install|add|remove|uninstall|update|ci|link|publish)\b/,
  /\bpip3?\s+(install|uninstall)\b/, /\b(apk|apt|apt-get|pkg)\s+(add|del|install|remove|purge|upgrade)\b/,
  /\bgit\s+(add|commit|push|pull|merge|rebase|reset|checkout|switch|restore|stash|cherry-pick|revert|tag|init|clone|clean|rm|mv)\b/,
  /\b(kill|pkill|killall)\b/,
];
const changesThings = (cmd) => CHANGES.some((re) => re.test(cmd));

// ---- files the agent must never edit
const PROTECTED = [/(^|\/)\.env(\.(?!example$)[^/]*)?$/, /(^|\/)\.git\//, /(^|\/)node_modules\//,
  /\.(pem|key|p12|keystore|jks)$/, /(^|\/)id_(rsa|ed25519|ecdsa)(\.pub)?$/];

const PLAN_PROMPT = `[PLAN MODE]
You are planning, not changing anything yet. Edits, writes and commands that modify files, git or
packages are blocked until the user approves your plan.
- Explore what you need: read files, search (rg, fd), git log/diff/status, run tests or builds to see the
  current state. For a wide search, use the subagent tool with the scout agent.
- Ask the user only what you can't find out yourself.
- End with the plan under a "Plan:" heading: numbered, concrete steps (files and functions to change, tests
  to add or run), then risks or open questions. Keep it short enough to read on a phone.`;

export default function (pi) {
  // A tool an installed package also provides is left to that package (pi won't start with two of the same name).
  const skip = new Set(String(process.env.SATURN_SKIP_TOOLS || "").split(",").filter(Boolean));
  const tool = (t) => { if (!skip.has(t.name)) pi.registerTool(t); };
  let todos = [];
  let plan = false;
  const checkpoints = new Map(); // user message entry id -> git stash ref, or "clean"

  // Saturn's app listens for these (ctx.ui.notify messages starting with "pimobile:").
  const tell = (ctx, e) => { if (ctx?.hasUI) ctx.ui.notify("pimobile:" + JSON.stringify(e), "info"); };

  // Saturn starts a chat with --saturn-plan when you turned plan on before sending its first message.
  pi.registerFlag("saturn-plan", { description: "Start this chat in plan mode", type: "boolean", default: false });

  const restore = (ctx) => {
    todos = []; plan = false;
    let planSet = false;
    for (const entry of ctx.sessionManager.getBranch()) {
      if (entry.type === "message" && entry.message.role === "toolResult" && entry.message.toolName === "todo_write")
        todos = entry.message.details?.todos ?? todos;
      if (entry.type === "custom" && entry.customType === "saturn-plan") { plan = !!entry.data?.on; planSet = true; }
    }
    if (!planSet && pi.getFlag("saturn-plan") === true) { plan = true; pi.appendEntry("saturn-plan", { on: true }); }
    tell(ctx, { type: "plan", on: plan });
  };
  pi.on("session_start", async (_e, ctx) => restore(ctx));
  pi.on("session_tree", async (_e, ctx) => restore(ctx));

  // ---------------------------------------------------------------- todo_write
  tool({
    name: "todo_write",
    label: "Tasks",
    description: "Write the task list for the current job: the whole list each time, every item with its status. " +
      "The user sees it pinned in the app while you work.",
    promptSnippet: "Track multi-step work as a visible task list",
    promptGuidelines: [
      "Use todo_write for any job with 3 or more steps: write the list before starting, keep exactly one item " +
      "in_progress, and mark each item completed as soon as it's done (not in batches at the end).",
      "Don't use todo_write for single quick tasks or plain questions.",
    ],
    parameters: Type.Object({
      todos: Type.Array(Type.Object({
        content: Type.String({ description: "The step, in a few words (imperative: 'Add login test')" }),
        status: Type.Union([Type.Literal("pending"), Type.Literal("in_progress"), Type.Literal("completed")]),
      })),
    }),
    async execute(_id, params) {
      todos = params.todos.map((t) => ({ content: String(t.content), status: t.status }));
      const done = todos.filter((t) => t.status === "completed").length;
      const now = todos.find((t) => t.status === "in_progress");
      return {
        content: [{ type: "text", text: `Task list saved (${done}/${todos.length} done${now ? `; now: ${now.content}` : ""}).` }],
        details: { todos },
      };
    },
  });

  // ---------------------------------------------------------------- plan mode
  const setPlan = (on, ctx) => {
    plan = on;
    pi.appendEntry("saturn-plan", { on });
    tell(ctx, { type: "plan", on });
  };
  pi.registerCommand("plan", {
    description: "Plan first: explore and propose a plan, change nothing until you approve it (/plan off to stop)",
    handler: async (args, ctx) => {
      const a = String(args || "").trim().toLowerCase();
      setPlan(a === "off" ? false : a === "on" ? true : !plan, ctx);
      if (ctx.hasUI) ctx.ui.notify(plan ? "Plan mode on: Saturn will explore and propose a plan, without changing anything."
        : "Plan mode off.", "info");
    },
  });
  // Saturn's composer switch uses this (no notice in the chat).
  pi.registerCommand("pimobile-plan", {
    description: "Saturn app: set plan mode",
    handler: async (args, ctx) => setPlan(String(args || "").trim() === "on", ctx),
  });

  pi.on("before_agent_start", async (event) => {
    if (!plan || event.messageType !== "user") return;
    return { message: { customType: "saturn-plan-context", content: PLAN_PROMPT, display: false } };
  });

  pi.on("tool_call", async (event) => {
    const name = event.toolName;
    if (name === "write" || name === "edit") {
      const p = String(event.input?.path ?? "");
      if (PROTECTED.some((re) => re.test(p)))
        return { block: true, reason: `${p} is protected (secrets, .git internals or installed packages). Don't edit it; ask the user if it really must change.` };
      if (plan) return { block: true, reason: "Plan mode: no edits yet. Finish the plan; the user approves it first." };
    }
    if (plan && name === "bash" && changesThings(String(event.input?.command ?? "")))
      return { block: true, reason: "Plan mode: this command changes things. Only look around for now; put it in the plan." };
  });

  // After a planning run, ask for approval right in the chat.
  pi.on("agent_settled", async (_e, ctx) => {
    if (!plan || !ctx.hasUI) return;
    const last = [...ctx.sessionManager.getBranch()].reverse()
      .find((e) => e.type === "message" && e.message.role === "assistant");
    const text = (last?.message?.content ?? []).map((c) => c.text ?? "").join("\n");
    if (!/plan:/i.test(text)) return;
    const choice = await ctx.ui.select("Plan ready", ["Approve and build it", "Keep planning"]);
    if (choice?.startsWith("Approve")) {
      setPlan(false, ctx);
      pi.sendUserMessage("Plan approved. Build it now: track the steps with todo_write, and run the tests or build to check your work before you finish.");
    }
  });

  // ---------------------------------------------------------------- checkpoints
  // Before the first step of each prompt: a snapshot of the tracked files ("clean" when nothing had changed).
  pi.on("turn_start", async (_e, ctx) => {
    const user = [...ctx.sessionManager.getBranch()].reverse().find((e) => e.type === "message" && e.message.role === "user");
    if (!user || checkpoints.has(user.id)) return;
    try {
      const r = await pi.exec("git", ["stash", "create"], { timeout: 15000 });
      if (r.code === 0) checkpoints.set(user.id, r.stdout.trim() || "clean");
    } catch {}
  });
  pi.on("session_before_fork", async (event, ctx) => {
    const ref = checkpoints.get(event.entryId);
    if (!ref || !ctx.hasUI) return;
    const choice = await ctx.ui.select("Restore the code too?", ["Yes, put the code back to that point", "No, keep the code as it is"]);
    if (!choice?.startsWith("Yes")) return;
    await pi.exec("git", ["checkout", "--", "."]);
    if (ref !== "clean") await pi.exec("git", ["stash", "apply", ref]);
    ctx.ui.notify("Code restored to that point.", "info");
  });
}
