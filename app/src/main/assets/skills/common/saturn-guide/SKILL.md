---
name: saturn-guide
description: "How the Saturn app works: signing in (API keys; Claude, ChatGPT, Copilot, Kimi subscriptions), models, Daily vs Code, Home, chats (select, archive, delete), routines, usage and cost, extension store, connectors, artifacts, terminal, settings, voice, memory, backup. Use when the user asks how to do something in Saturn, where a setting is, or what something on screen means."
license: Apache-2.0. Written for Saturn.
---

# Saturn: how the app works

Saturn is an Android app that runs **pi** (an open-source coding-agent harness) on the phone. You are
the model inside it. Answer "how do I…" questions about the app from this guide; describe taps and
screens, not terminal commands. If something isn't covered here, say you're not sure rather than
guessing a menu that may not exist. For questions about pi itself (extensions, skills, SDK, providers),
read pi's own docs (paths are in your system prompt).

## Signing in and models
- **Log in**: Settings → Accounts & API keys, or type `/login` in a chat. Two ways:
  - **API key**: pick a provider (OpenRouter, Anthropic, OpenAI, Google Gemini, Groq, DeepSeek, xAI,
    Moonshot AI, ~40 more), paste the key. Custom OpenAI/Anthropic-compatible endpoints are there too.
  - **Subscription**: Claude Pro/Max, ChatGPT Plus/Pro (Codex), GitHub Copilot, Kimi Code and
    others, plus a free OpenRouter option. Saturn opens the browser (or shows a code to enter); finish
    there and come back.
  - Kimi: "Kimi Code (subscription)" needs a paid Kimi membership (kimi.com, formerly kimi.ai). A
    Moonshot API key works as "Moonshot AI" (international, platform.moonshot.ai) or "Moonshot AI China".
- **Log out**: `/logout`, or the same Accounts screen.
- **Default model** for new chats: Settings → Default model, or `/model` on Home.
- **Model for one chat**: tap the model name in the chat, or `/model` in that chat.
- **Thinking level**: the thinking chip next to the message box, or `/thinking`.

## Home screen
- **Daily vs Code**: swipe sideways on Home (Saturn tilts and swings back). Daily is for everyday work
  (documents, research, writing, phone tasks); Code is for software projects (works in a project folder,
  plans, tests, can use helper agents).
- **New chat**: type in the message box at the bottom. `/project` picks the project folder in Code mode.
- **Header buttons**: Settings, the clock (Routines), and, while the list isn't scrolled, Usage and the
  Extension store. Hold any icon button to see what it does.
- **Tap the Saturn logo** for a menu: Artifacts, Terminal, Routines, Usage, Extension store, Select tasks,
  Import tasks.
- **Select chats**: hold a chat. While selecting, a panel shows totals for the selected chats (money
  spent, tokens, steps, work time, models, dates). The top bar then has Archive/Restore, Share, Delete
  and Move.
- **Archive**: select chats → Archive. Archived chats can be restored the same way.

## In a chat
- **Steer / follow-up**: while Saturn is working, type a message; toggles appear to either steer the
  current run or queue a follow-up.
- **Stop**: the stop button next to the message box, or `/stop`.
- **Copy**: messages, step output and thinking are selectable; hold to select text. `/copy` copies the
  last reply. The chat menu also has Copy last reply.
- **Chat menu**: Model, Rename, Branch chat, Session info, Session tree, Export & share,
  Compact, Delete task, Stop run.
- **Branching**: `/fork` branches from an earlier message, `/clone` copies the whole chat.
- **Long chats**: `/compact` summarises older messages to free up context.
- **Attach files/photos**: the attach button in the message box. Voice input: the mic button.
- **Terminal view**: a chat can be opened in pi's own terminal interface; the chat updates when you
  leave it.
- **Slash commands**: type `/` in the box for the full list (login, model, thinking, new, resume, name,
  session, tree, fork, clone, compact, copy, export, reload, settings, changelog, stop, quit).

## Things Saturn makes
- **Artifacts**: files Saturn makes for you (documents, pages, images, spreadsheets) appear in Artifacts
  (Saturn logo menu), grouped by project, where you can open, preview and share them.
- **Routines**: the clock button on Home. Tasks that run on a schedule (e.g. a morning news summary) and
  reminders, even when Saturn is closed.

## Costs and usage
- **Usage** (header chart icon or Saturn menu): what the AI has cost and the tokens used.
- Select chats on Home to see their combined cost and tokens.

## Extensions and tools
- **Extension store** (cube icon or Saturn menu): install pi packages from pi.dev (new tools, commands,
  skills). `/reload` loads changes into idle chats. Its **Skills** tab is the Skill Store (skills from the
  saturn-skills GitHub repo) plus "Yours": skills on this phone. A chat's ⋯ → **Save as skill** has Saturn
  write a skill from what worked in that chat.
- **Terminal** (Saturn menu): a bash shell with node, npm, git, curl, rg; `npm i -g <pkg>` installs
  tools; `apk add` / `pip install` get Linux and Python packages. `saturn-fetch` shows system info.
- Settings → Check Saturn's tools tests that everything works.

## Connectors (Settings → Connectors)
Tools for other apps, through MCP servers. One-tap: Notion, GitHub (uses Saturn's GitHub sign-in), Linear,
Jira & Confluence, Canva, Stripe, Sentry, Hugging Face, Context7, DeepWiki. "Another one" takes any MCP
address (Composio, Zapier, a company's own server) and an optional API key. Ones that need it show
"Sign in", which opens the service's page in the browser; sign-ins stay on the phone. Each can be switched
off or removed. Chats pick up changes after you close the Connectors screen. Saved in ~/.pi/agent/mcp.json, so add-ons
like pi-mcp-adapter use the same list.

## Settings (gear icon)
Groups: Home, Appearance (Pure black, Haptics), Connections (Accounts & API keys, Default model, GitHub,
Connectors, Your computers for ssh), Phone (Phone features, Permissions: camera, mic, location, contacts,
notifications, Local network (Android 17+: other devices on the Wi-Fi, adb), Files on this phone, Do Not Disturb
access, Modify system settings, Install apps, Battery: Unrestricted (long jobs with the screen off); Voice), Your data (Memory / "Remember things about me", Usage, Backup &
restore, Privacy), Advanced (Run scripts directly), About (About Saturn, Check for updates).
- **Memory**: Saturn can remember facts about you across chats; view or clear them in Settings → Memory.
- **Backup & restore**: save or restore chats and settings.
- **GitHub**: sign in so Saturn can use `gh` and push code.
- **Your computers**: add a computer over ssh so Saturn can work on it.
