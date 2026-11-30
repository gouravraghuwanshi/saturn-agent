<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" width="88" alt="Saturn icon">
</p>

<h1 align="center">Saturn</h1>

<p align="center"><b>Your phone was made to be looked at. Saturn makes it work.</b><br>
A real AI agent that runs on Android, with a shell, Node, git, Linux and your phone's own hardware.<br>
No root. No Termux. No server of ours.<br><br>
<a href="https://gouravraghuwanshi.github.io/saturn-agent/"><b>Website</b></a> · <a href="../../releases/latest"><b>Download</b></a> · <a href="https://pi.dev"><b>Pi</b></a></p>

<p align="center">
  <img src="docs/media/saturn-demo.gif" width="300" alt="Saturn running a task on Android">
  <br><sub><a href="docs/media/saturn-demo.mp4">Full-quality video</a></sub>
</p>

<p align="center"><i>"One must still have chaos in oneself to give birth to a dancing star."</i><br><sub>Friedrich Nietzsche, <i>Thus Spoke Zarathustra</i></sub></p>

---

A phone in your pocket holds more computing power than the machines that once sent people to the Moon, and it spends its days showing you other people's photographs.

Saturn refuses that fate for it.

It is not a chat window. It has **hands**. It runs commands, writes files, installs what it lacks, turns on the torch, sets the alarm, opens the pull request. Give it a task, lock the screen, walk away. It reads, it acts, it fails, it reads the failure, and it tries again. When you return, there is a tick where there was a question.

[Pi](https://pi.dev) is the mind that runs every task. Saturn is the body: an on-device Linux, the phone's senses, and an app made to be held in one hand.

## I. Two natures, one planet

Saturn has two modes, and it keeps them apart.

**✦ Daily** is for the work of living: documents, research, plans, errands.
**</> Code** is for the work of building: projects, tests, diffs and commits.

Each mode keeps its own projects, its own chats and its own colour (amber and violet by default, yours to choose). Flip the switch and the whole app changes colour with it. Hold a chat to move it to the other side, or move a whole project at once.

### Daily, for the work of living

- **It makes real files.** PDFs, Word documents, spreadsheets and slide decks, made with proper libraries, never by hand. Before handing a file over, it opens it and looks.
- **It researches like a team.** For a real question, it sends researcher helpers out in parallel, then writes one answer in which every claim carries its source.
- **It searches and reads the web** on its own, without needing a browser window.
- **It remembers you.** Say *"remember that I prefer short answers"* once, and every chat after that knows it. Settings → Memory shows what it keeps and lets you forget any of it.
- **It finds what you said before.** *"What did we decide about the trip?"* searches your past chats.

### Code, for the work of building

- **It plans before it touches anything.** Turn on **plan** and Saturn explores, reads and runs the tests, but changes nothing. It returns with a plan and waits for your *yes*.
- **You watch the work happen.** A live task list ticks off each step as it goes.
- **It sends helpers.** A *scout* searches the codebase, a *planner* thinks the change through, a *reviewer* checks the diff, a *worker* takes a piece. Each runs on its own and brings back only what matters.
- **It will not touch what is sacred.** `.env` files, keys, `.git` internals and `node_modules` are off limits.
- **Every message leaves a save point.** Branch the chat from an earlier message and Saturn offers to put the code back exactly as it was then.
- **It verifies.** It runs the tests or the build before it claims success, and it writes what it learns about your project into `AGENTS.md` for the next chat.

## II. On self-overcoming

Speed and depth are both virtues, and you choose between them with the **thinking level**.

At **low or medium** thinking, Saturn makes the thing well, looks at it once, fixes what is wrong and hands it over.

At **high** thinking, it turns on its own work. It reviews it as a demanding expert would (content, accuracy, layout, design), improves it and looks again. It keeps going until its own doubt finds nothing left to fix.

And at any level, *"polish it"* sends it back for one more pass.

## III. It takes what it lacks

Every Android phone runs Linux, behind a locked door. Saturn ships its own:

- **Built in:** Node.js, npm, bash, git, ripgrep, ssh, `jq`, `pdftotext` and more, available the moment the app opens.
- **On demand:** the first time a task needs more, Saturn downloads a small Alpine Linux (about 4 MB) and sets it up beside itself. After that, `apk add ffmpeg`, `pip install pandas`, Python, LibreOffice: whatever the task calls for, it installs. `apt install` is understood too, and translated for Alpine.
- **A terminal** for when you want the shell yourself.

## IV. It knows it is on a phone

- **Phone senses:** torch, camera, location, sensors, battery, notifications, speech, contacts, files, other apps, APK installs, wallpaper, brightness and downloads, through Termux:API-compatible commands (`termux-torch`, `termux-camera-photo`, `saturn-open-app`…). These calls go through a local, token-protected bridge and a small native Rust tool. Anything sensitive asks first, on Android's own confirmation screen.
- **Time:** `saturn-schedule` sets Android alarms for one-off timers and cron-style routines that run even when the app is closed.
- **Reach:** an in-app browser the agent can read and drive, GitHub sign-in for `gh` and `git`, and SSH into your other machines.
- **Android, fully:** share and drag-and-drop target, replies from notifications, home-screen widget, quick-settings tile, voice input, AppFunctions, and layouts for tablets, foldables and DeX.
- **Many tasks at once:** every chat is its own `pi --mode rpc` process with a lasting session you can return to, branch or export. Things Saturn makes for you collect in **Artifacts**, ready to open or share.
- **Any model:** sign in with ChatGPT, Claude, Copilot and others, or bring a key (OpenRouter, Anthropic, OpenAI…). Choose the model and thinking level per chat or per project.

## V. What would have killed it

An agent is only as strong as the add-ons it trusts. In Pi, one broken extension stops everything.

Saturn does not let that happen. It tests every add-on you install from its Extension store, and rolls back any that would stop it from starting. If an installed add-on breaks later, after an update for example, Saturn switches off just that add-on, restarts your chats and tells you what it did. If an add-on brings a tool Saturn already has built in, Saturn steps aside and lets yours win.

Idle chats end their process after a few minutes and come back in about a second, so Saturn costs your phone nothing while it waits.

## Privacy

There are no accounts, no ads, no analytics and no server of ours. Files, projects, memory and credentials stay in the app's private storage. Data leaves the phone only for the AI provider you chose, and for the services you connect yourself (GitHub, SSH, websites the agent visits). See [PRIVACY.md](PRIVACY.md).

## Install

Download the APK from [Releases](../../releases). It needs **Android 10+** on **arm64-v8a**.

Saturn checks for new releases itself, and verifies every update against its own signing key before installing it.

## Optional: control other apps

To let the agent read and tap other apps, install the separate [Phone Control](https://github.com/gouravraghuwanshi/phone-control-mcp) MCP server. It uses Android's Accessibility API, with an explicit stop button and confirmation for sensitive actions. Saturn itself does not use the Accessibility API.

## How it works

Since `targetSdk 29`, Android refuses to run programs from an app's writable storage, but it will load native libraries shipped inside the APK. So Saturn packages Termux-built binaries as `lib*.so` files in `jniLibs` (`useLegacyPackaging = true`) and links them into a small `usr/` prefix at startup. The optional Alpine Linux runs through `proot`, shipped the same way.

The Jetpack Compose app talks to each `pi --mode rpc` process over JSON on stdio. Phone commands call back into the app over a local, token-authenticated bridge. Saturn's own skills (documents, research) and Pi extensions (memory, web, plan mode, task list, helpers, checkpoints) ship as app assets and load according to the chat's mode.

## Build from source

You need JDK 17, the Android SDK (platform 37, NDK r29), Node.js/npm, and Rust (rustup with the `aarch64-linux-android` target).

```sh
python3 -I runtime/import_termux.py   # toolchain -> jniLibs + assets (sha256-verified)
runtime/build-pi-bundle.sh            # official Pi from npm -> assets/pi-bundle.zip
runtime/build-saturn.sh               # Saturn's native tools (Rust) -> jniLibs/libx_saturn.so
runtime/fetch-musl.sh                 # musl loader + libgcc_s for Linux musl programs -> jniLibs (sha256-verified)
runtime/build-addons.sh               # Android builds of native add-ons extensions need (node-pty) -> assets
python3 -I runtime/fetch-proot.py     # proot for the optional Alpine Linux -> jniLibs (sha256-verified)
./gradlew assembleRelease
```

See [RELEASING.md](RELEASING.md) for signing and releases, and [TESTING.md](TESTING.md) for what to check on a real phone.

## Contributing

Bug reports, ideas and pull requests are welcome. For a bug, tell us what you asked Saturn to do and what it did instead.

## Thanks

Saturn stands on the shoulders of others:

- [Pi](https://pi.dev) by Earendil Works, the agent harness behind every task, and its example extensions
- [Node.js](https://nodejs.org) and [npm](https://github.com/npm/cli)
- [Termux](https://github.com/termux) packages, terminal view and `proot`
- [Alpine Linux](https://alpinelinux.org)
- [Anthropic's skills](https://github.com/anthropics/skills) (Apache-2.0) for documents and design, adapted for the phone
- Inter and JetBrains Mono fonts

See [THIRD_PARTY.md](THIRD_PARTY.md) for licences. Saturn is not affiliated with Earendil Works, Termux, Alpine Linux or Anthropic.

## License

[Apache-2.0](LICENSE) for Saturn's own code. Bundled components keep their own licences.
