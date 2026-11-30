// saturn-core — built-in extension of the Saturn Android app, loaded by every chat (and by helper agents).
//  - memory: lasting facts about the user, kept in ~/.saturn/memory.md, shown to every chat; the user can
//    see and delete them in Settings → Memory, and turn memory off there;
//  - search_chats: finds earlier conversations (pi's session files) by words in them;
//  - web_search / web_fetch: search the web and read pages as text, without the in-app browser (so helper
//    agents can research in parallel).
// Installed into ~/.pi/agent/extensions/ by the app on every start.
import { Type } from "typebox";
import { readFileSync, writeFileSync, mkdirSync, existsSync, readdirSync, statSync } from "node:fs";
import { join, dirname } from "node:path";
import { homedir } from "node:os";

const HOME = homedir();
const MEMORY = join(HOME, ".saturn", "memory.md");
const MEMORY_OFF = join(HOME, ".saturn", "memory-off");
const SESSIONS = join(HOME, ".pi", "agent", "sessions");
const UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

const text = (t, details) => ({ content: [{ type: "text", text: t }], details });
const memoryOn = () => !existsSync(MEMORY_OFF);
const readMemory = () => {
  try { return readFileSync(MEMORY, "utf8").split("\n").map((l) => l.replace(/^- /, "").trim()).filter(Boolean); }
  catch { return []; }
};
const writeMemory = (items) => {
  mkdirSync(dirname(MEMORY), { recursive: true });
  writeFileSync(MEMORY, items.map((i) => `- ${i}`).join("\n") + (items.length ? "\n" : ""));
};

// ---- HTML to readable text (enough for articles, docs and search results)
const ENTITIES = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", "#39": "'" };
const decode = (s) => s.replace(/&(#x?[0-9a-f]+|[a-z]+);/gi, (m, e) => {
  if (e[0] === "#") { const n = e[1].toLowerCase() === "x" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10); return Number.isFinite(n) ? String.fromCodePoint(n) : m; }
  return ENTITIES[e.toLowerCase()] ?? m;
});
function htmlToText(html) {
  const title = decode((html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1] ?? "").trim());
  let body = html.replace(/<(script|style|noscript|svg|head|nav|footer|form)[\s\S]*?<\/\1>/gi, " ")
    .replace(/<!--[\s\S]*?-->/g, " ")
    .replace(/<(br|\/p|\/div|\/li|\/h[1-6]|\/tr|\/section|\/article)[^>]*>/gi, "\n")
    .replace(/<li[^>]*>/gi, "\n- ").replace(/<h([1-6])[^>]*>/gi, (_, n) => "\n" + "#".repeat(+n) + " ")
    .replace(/<[^>]+>/g, " ");
  body = decode(body).replace(/[ \t\f\r]+/g, " ").replace(/ *\n */g, "\n").replace(/\n{3,}/g, "\n\n").trim();
  return { title, body };
}

async function get(url, signal, init = {}) {
  const r = await fetch(url, { redirect: "follow", signal, ...init, headers: { "User-Agent": UA, "Accept-Language": "en", ...(init.headers || {}) } });
  if (!r.ok) throw new Error(`HTTP ${r.status} for ${url}`);
  return r;
}

const QUICK = `## How hard to work: quick (the user's thinking level is low or medium)
Do it well, but don't over-check: look at the finished result once, fix what's wrong, re-check only the fix.
If the user asks to polish, improve or perfect it, do a full review-and-improve pass.`;
const THOROUGH = `## How hard to work: thorough (the user chose a high thinking level)
Quality matters more than speed here. After the first version, review it critically as a demanding expert
would (content, accuracy, layout, design, completeness), improve it, and look again. Repeat until a
review finds nothing worth improving (usually 2-3 passes). Say in one line what you improved.`;

export default function (pi) {
  // A tool an installed package also provides is left to that package (pi won't start with two of the same name).
  const skip = new Set(String(process.env.SATURN_SKIP_TOOLS || "").split(",").filter(Boolean));
  const tool = (t) => { if (!skip.has(t.name)) pi.registerTool(t); };
  // ------------------------------------------------------------------ memory
  pi.on("before_agent_start", async (event) => {
    const o = event.systemPromptOptions;
    if (!o?.sections) return;
    const items = memoryOn() ? readMemory() : [];
    if (items.length) o.sections["user-memory"] = "What you remember about the user (from earlier chats; use it when relevant, " +
      "don't recite it):\n" + items.map((i) => `- ${i}`).join("\n");
    else delete o.sections["user-memory"];
    // How hard to work follows the thinking level the user picked: high and above means thorough.
    const level = String(pi.getThinkingLevel?.() ?? "");
    o.sections["saturn-effort"] = level === "high" || level === "xhigh" ? THOROUGH : QUICK;
  });

  tool({
    name: "memory",
    label: "Memory",
    description: "Remember or forget a lasting fact about the user across all chats (their name, preferences, " +
      "ongoing projects, how they like answers). Memory is shown to every future chat.",
    promptSnippet: "Remember lasting facts about the user across chats",
    promptGuidelines: [
      "Use memory (action add) when the user tells you something lasting about themselves or how they want you to " +
      "work, or asks you to remember something. One short fact per call, in third person ('Prefers metric units').",
      "Don't use memory for one-off details, secrets, passwords, or sensitive topics (health, beliefs, finances) " +
      "unless the user asks you to remember them. Use memory with action remove when they ask you to forget.",
    ],
    parameters: Type.Object({
      action: Type.Union([Type.Literal("add"), Type.Literal("remove"), Type.Literal("list")]),
      fact: Type.Optional(Type.String({ description: "The fact to add, or words of the one to remove" })),
    }),
    async execute(_id, p) {
      if (!memoryOn()) return text("Memory is turned off in Saturn's settings; nothing was saved.", { items: [] });
      let items = readMemory();
      const f = (p.fact ?? "").trim();
      if (p.action === "add" && f) {
        if (!items.some((i) => i.toLowerCase() === f.toLowerCase())) items.push(f.replace(/\n+/g, " "));
        writeMemory(items);
        return text(`Remembered: ${f}`, { items });
      }
      if (p.action === "remove" && f) {
        const low = f.toLowerCase();
        const kept = items.filter((i) => !i.toLowerCase().includes(low));
        writeMemory(kept);
        return text(kept.length < items.length ? `Forgot ${items.length - kept.length} item(s).` : "Nothing matched.", { items: kept });
      }
      return text(items.length ? items.map((i) => `- ${i}`).join("\n") : "Nothing remembered yet.", { items });
    },
  });

  // ------------------------------------------------------------ search_chats
  tool({
    name: "search_chats",
    label: "Search past chats",
    description: "Search the user's earlier Saturn chats for words or a phrase. Returns matching chats (date and " +
      "first message) with the lines that matched.",
    promptSnippet: "Search the user's earlier chats",
    promptGuidelines: ["Use search_chats when the user refers to something from an earlier conversation that isn't in this one."],
    parameters: Type.Object({
      query: Type.String({ description: "Words to look for (all must appear in a message)" }),
      limit: Type.Optional(Type.Number({ description: "Most chats to return (default 8)" })),
    }),
    async execute(_id, p, signal) {
      const words = p.query.toLowerCase().split(/\s+/).filter((w) => w.length > 1);
      if (!words.length) return text("Give some words to search for.", { results: [] });
      const files = [];
      const walk = (d, depth = 0) => {
        let names; try { names = readdirSync(d); } catch { return; }
        for (const n of names) {
          const f = join(d, n);
          if (n.endsWith(".jsonl")) { try { files.push({ f, t: statSync(f).mtimeMs }); } catch {} }
          else if (depth < 3) { try { if (statSync(f).isDirectory()) walk(f, depth + 1); } catch {} }
        }
      };
      walk(SESSIONS);
      files.sort((a, b) => b.t - a.t);
      const results = [];
      for (const { f, t } of files) {
        if (signal?.aborted || results.length >= (p.limit ?? 8)) break;
        let first = "", hits = [];
        let raw; try { raw = readFileSync(f, "utf8"); } catch { continue; }
        for (const line of raw.split("\n")) {
          if (!line.includes('"message"')) continue;
          let e; try { e = JSON.parse(line); } catch { continue; }
          const m = e.message; if (!m || (m.role !== "user" && m.role !== "assistant")) continue;
          const s = (typeof m.content === "string" ? m.content : (m.content || []).map((c) => c.text || "").join(" ")).replace(/\s+/g, " ");
          if (m.role === "user" && !first) first = s.slice(0, 100);
          const low = s.toLowerCase();
          if (words.every((w) => low.includes(w))) {
            const i = low.indexOf(words[0]);
            hits.push(`${m.role}: …${s.slice(Math.max(0, i - 80), i + 160)}…`);
          }
        }
        if (hits.length) results.push({ date: new Date(t).toISOString().slice(0, 10), chat: first, matches: hits.slice(0, 3) });
      }
      if (!results.length) return text(`No earlier chats mention "${p.query}".`, { results });
      return text(results.map((r) => `## ${r.date} · ${r.chat}\n${r.matches.join("\n")}`).join("\n\n"), { results });
    },
  });

  // -------------------------------------------------------------- web_search
  tool({
    name: "web_search",
    label: "Web search",
    description: "Search the web. Returns the top results with title, URL and snippet. Read pages with web_fetch.",
    promptSnippet: "Search the web for current information",
    promptGuidelines: [
      "Use web_search for facts that may have changed or that you aren't sure of, then web_fetch the best sources " +
      "before answering; cite the URLs you used.",
    ],
    parameters: Type.Object({
      query: Type.String(),
      count: Type.Optional(Type.Number({ description: "Results to return (default 8, max 15)" })),
    }),
    async execute(_id, p, signal) {
      const want = Math.min(p.count ?? 8, 15);
      const strip = (s) => decode((s || "").replace(/<[^>]+>/g, "")).replace(/\s+/g, " ").trim();
      const clean = (url) => {
        url = decode(url);
        const u = url.match(/[?&]uddg=([^&]+)/); if (u) url = decodeURIComponent(u[1]);
        return url.startsWith("//") ? "https:" + url : url;
      };
      const q = encodeURIComponent(p.query);
      const results = [];
      // DuckDuckGo's HTML page, then its lite page (the two lay results out differently).
      const html = await (await get(`https://html.duckduckgo.com/html/?q=${q}`, signal)).text();
      for (const block of html.split(/class="result results_links/).slice(1)) {
        const a = block.match(/class="result__a"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/);
        if (!a) continue;
        const url = clean(a[1]);
        if (/duckduckgo\.com\/y\.js/.test(url)) continue; // ads
        results.push({ title: strip(a[2]), url, snippet: strip(block.match(/class="result__snippet"[^>]*>([\s\S]*?)<\/a>/)?.[1]) });
        if (results.length >= want) break;
      }
      if (!results.length) {
        const lite = await (await get(`https://lite.duckduckgo.com/lite/?q=${q}`, signal)).text();
        const links = [...lite.matchAll(/<a[^>]+href="([^"]+)"[^>]*class=['"]result-link['"][^>]*>([\s\S]*?)<\/a>/g)];
        const snips = [...lite.matchAll(/class=['"]result-snippet['"][^>]*>([\s\S]*?)<\/td>/g)].map((m) => strip(m[1]));
        links.slice(0, want).forEach((m, i) => results.push({ title: strip(m[2]), url: clean(m[1]), snippet: snips[i] || "" }));
      }
      if (!results.length) return text(`No results for "${p.query}" (the search service may be busy; try other words, or the in-app browser).`, { results });
      return text(results.map((x, i) => `${i + 1}. ${x.title}\n   ${x.url}\n   ${x.snippet}`).join("\n"), { results });
    },
  });

  // --------------------------------------------------------------- web_fetch
  tool({
    name: "web_fetch",
    label: "Read web page",
    description: "Download a web page (or a text/JSON URL) and return its readable text. Long pages are cut; " +
      "use offset to read further.",
    promptSnippet: "Read a web page as text",
    parameters: Type.Object({
      url: Type.String({ description: "http(s) URL" }),
      offset: Type.Optional(Type.Number({ description: "Character to start from (for long pages)" })),
    }),
    async execute(_id, p, signal) {
      if (!/^https?:\/\//i.test(p.url)) throw new Error("web_fetch needs an http(s) URL");
      const r = await get(p.url, signal);
      const type = r.headers.get("content-type") || "";
      if (/pdf|image|audio|video|zip|octet-stream/.test(type))
        return text(`That URL is ${type}, not a web page. Download it with curl and read it with the right tool.`, { url: p.url, type });
      const raw = await r.text();
      const { title, body } = /html/.test(type) || /^\s*</.test(raw) ? htmlToText(raw) : { title: "", body: raw };
      const start = Math.max(0, p.offset ?? 0), LIMIT = 20000;
      const part = body.slice(start, start + LIMIT);
      const more = body.length > start + LIMIT ? `\n\n[cut at ${start + LIMIT} of ${body.length} characters; call web_fetch with offset ${start + LIMIT} for more]` : "";
      return text(`${title ? `# ${title}\n` : ""}${r.url}\n\n${part}${more}`, { url: r.url, title, length: body.length });
    },
  });
}
