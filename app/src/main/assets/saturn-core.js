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
import http from "node:http";
import https from "node:https";
import { lookup } from "node:dns/promises";
import { isIP } from "node:net";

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

// ---- web_fetch: public http(s) pages only (no loopback/LAN/metadata SSRF), bounded size and time.
const FETCH_TIMEOUT_MS = 15000;
const MAX_FETCH_BYTES = 2 * 1024 * 1024;

function parseIPv6(ip) {
  let s = String(ip).toLowerCase();
  const v4 = /^(.*:)(\d{1,3}(?:\.\d{1,3}){3})$/.exec(s);
  if (v4) {
    if (isIP(v4[2]) !== 4) return null;
    const p = v4[2].split(".").map(Number);
    s = v4[1] + ((p[0] << 8) | p[1]).toString(16) + ":" + ((p[2] << 8) | p[3]).toString(16);
  }
  const halves = s.split("::");
  if (halves.length > 2) return null;
  const head = halves[0] ? halves[0].split(":") : [];
  const tail = halves.length === 2 && halves[1] ? halves[1].split(":") : [];
  const missing = 8 - head.length - tail.length;
  if ((halves.length === 1 && head.length !== 8) || (halves.length === 2 && missing < 1)) return null;
  const parts = halves.length === 2 ? [...head, ...Array(missing).fill("0"), ...tail] : head;
  if (parts.length !== 8) return null;
  const nums = [];
  for (const part of parts) {
    if (!/^[0-9a-f]{1,4}$/.test(part)) return null;
    nums.push(parseInt(part, 16));
  }
  return nums;
}

function ipv4FromPair(hi, lo) {
  return `${(hi >> 8) & 255}.${hi & 255}.${(lo >> 8) & 255}.${lo & 255}`;
}

function privateIPv4(a, b, c) {
  return a === 0 || a === 10 || a === 127 || a >= 224 ||
    (a === 100 && b >= 64 && b <= 127) ||
    (a === 169 && b === 254) ||
    (a === 172 && b >= 16 && b <= 31) ||
    (a === 192 && b === 0 && (c === 0 || c === 2)) ||
    (a === 192 && b === 88 && c === 99) ||
    (a === 192 && b === 168) ||
    (a === 198 && (b === 18 || b === 19)) ||
    (a === 198 && b === 51 && c === 100) ||
    (a === 203 && b === 0 && c === 113);
}

function privateAddress(ip) {
  const kind = isIP(ip);
  if (kind === 4) {
    const [a, b, c] = ip.split(".").map(Number);
    return privateIPv4(a, b, c);
  }
  if (kind !== 6) return true;
  const g = parseIPv6(ip);
  if (!g) return true;
  // IPv4-compatible (::a.b.c.d) and IPv4-mapped (::ffff:a.b.c.d): check the embedded IPv4.
  if (g[0] === 0 && g[1] === 0 && g[2] === 0 && g[3] === 0 && g[4] === 0 && (g[5] === 0 || g[5] === 0xffff)) {
    return privateAddress(ipv4FromPair(g[6], g[7]));
  }
  // IPv4-translated (::ffff:0:a.b.c.d).
  if (g[0] === 0 && g[1] === 0 && g[2] === 0 && g[3] === 0 && g[4] === 0xffff && g[5] === 0) {
    return privateAddress(ipv4FromPair(g[6], g[7]));
  }
  // NAT64 well-known prefix 64:ff9b::/96 carries an IPv4 address; the local-use /48 is never public.
  if (g[0] === 0x0064 && g[1] === 0xff9b) {
    if (g[2] === 0 && g[3] === 0 && g[4] === 0 && g[5] === 0) return privateAddress(ipv4FromPair(g[6], g[7]));
    return true;
  }
  // 6to4 (2002::/16) embeds an IPv4 address in the next two groups.
  if (g[0] === 0x2002) return privateAddress(ipv4FromPair(g[1], g[2]));
  // Teredo (2001::/32) tunnels IPv6 over UDP and is not a normal public unicast destination.
  if (g[0] === 0x2001 && g[1] === 0) return true;
  // Only global unicast 2000::/3 is allowed; this also rejects loopback, ULA, link-local and multicast.
  if ((g[0] & 0xe000) !== 0x2000) return true;
  // Special-purpose ranges inside 2000::/3: IETF protocol assignments (2001::/23),
  // documentation (2001:db8::/32, 3fff::/20), and benchmarking (2001:2::/48, covered above).
  if (g[0] === 0x2001 && (g[1] <= 0x01ff || g[1] === 0x0db8)) return true;
  if (g[0] === 0x3fff && g[1] <= 0x0fff) return true;
  return false;
}

function withAbort(promise, signal) {
  if (!signal) return promise;
  if (signal.aborted) return Promise.reject(signal.reason ?? new Error("Aborted"));
  return new Promise((resolve, reject) => {
    const abort = () => reject(signal.reason ?? new Error("Aborted"));
    signal.addEventListener("abort", abort, { once: true });
    promise.then(
      (value) => { signal.removeEventListener("abort", abort); resolve(value); },
      (err) => { signal.removeEventListener("abort", abort); reject(err); },
    );
  });
}

async function resolvePublic(host, signal) {
  const bare = host.replace(/^\[|\]$/g, "");
  if (!bare || bare.includes("%")) throw new Error(`${host} is not a valid host`);
  const family = isIP(bare);
  const addrs = family
    ? [{ address: bare, family }]
    : await withAbort(lookup(bare, { all: true, verbatim: true }), signal);
  if (!addrs.length || addrs.some((a) => privateAddress(a.address)))
    throw new Error(`${host} is a local or private address; web_fetch only reads public pages`);
  return addrs[0];
}

async function fetchPublic(rawUrl, signal) {
  const timeout = AbortSignal.timeout(FETCH_TIMEOUT_MS);
  const combined = signal ? AbortSignal.any([signal, timeout]) : timeout;
  let current = rawUrl;
  for (let hop = 0; hop <= 5; hop++) {
    if (combined.aborted) throw combined.reason ?? new Error("Aborted");
    let u;
    try { u = new URL(current); } catch { throw new Error(`Not a valid URL: ${current}`); }
    if (u.protocol !== "http:" && u.protocol !== "https:") throw new Error("web_fetch needs an http(s) URL");
    const pinned = await resolvePublic(u.hostname, combined);
    const mod = u.protocol === "https:" ? https : http;
    const { res, req } = await new Promise((ok, fail) => {
      const req = mod.request(u, {
        method: "GET", signal: combined,
        // Pin the connection to the address we just checked (no DNS-rebinding to a private IP).
        // Node's happy-eyeballs asks for all: true; honor both callback shapes.
        lookup: (_h, opts, cb) => {
          if (opts?.all) cb(null, [{ address: pinned.address, family: pinned.family }]);
          else cb(null, pinned.address, pinned.family);
        },
        headers: { "User-Agent": UA, "Accept-Language": "en", "Accept-Encoding": "identity" },
      }, (res) => ok({ res, req }));
      req.on("error", fail);
      req.end();
    });
    const status = res.statusCode || 0;
    if ([301, 302, 303, 307, 308].includes(status) && res.headers.location) {
      res.resume();
      req.destroy();
      let next;
      try { next = new URL(res.headers.location, u).toString(); } catch { throw new Error(`Bad redirect from ${current}`); }
      current = next;
      continue;
    }
    if (status < 200 || status >= 300) { res.resume(); req.destroy(); throw new Error(`HTTP ${status} for ${current}`); }
    const chunks = []; let total = 0;
    try {
      for await (const chunk of res) {
        total += chunk.length;
        if (total > MAX_FETCH_BYTES) throw new Error(`Page is larger than ${MAX_FETCH_BYTES / 1024 / 1024} MB`);
        chunks.push(chunk);
      }
    } finally { req.destroy(); }
    return { url: current, status, headers: res.headers, body: Buffer.concat(chunks, total).toString("utf8") };
  }
  throw new Error("Too many redirects");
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
      const r = await fetchPublic(p.url, signal);
      const type = String(r.headers["content-type"] || "");
      if (/pdf|image|audio|video|zip|octet-stream/.test(type))
        return text(`That URL is ${type}, not a web page. Download it with curl and read it with the right tool.`, { url: p.url, type });
      const raw = r.body;
      const { title, body } = /html/.test(type) || /^\s*</.test(raw) ? htmlToText(raw) : { title: "", body: raw };
      const start = Math.max(0, p.offset ?? 0), LIMIT = 20000;
      const part = body.slice(start, start + LIMIT);
      const more = body.length > start + LIMIT ? `\n\n[cut at ${start + LIMIT} of ${body.length} characters; call web_fetch with offset ${start + LIMIT} for more]` : "";
      return text(`${title ? `# ${title}\n` : ""}${r.url}\n\n${part}${more}`, { url: r.url, title, length: body.length });
    },
  });
}
