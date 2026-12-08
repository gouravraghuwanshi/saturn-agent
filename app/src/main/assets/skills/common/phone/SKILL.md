---
name: phone
description: "Use the phone and the user's other machines: torch, camera, microphone, location, sensors, notifications, volume, clipboard, contacts, calls/SMS, apps, wallpaper, the phone's own files, the local network and adb; timers, reminders and recurring jobs (saturn-schedule); GitHub (gh); the user's computers over ssh; other apps through the phone MCP. Read before using any of these."
license: Apache-2.0. Written for Saturn.
---

# The phone, schedules, GitHub and computers

## Phone features
Termux:API-compatible commands (run them with bash):
- termux-torch on|off · termux-battery-status · termux-vibrate [-d ms] · termux-volume [stream vol]
- termux-tts-speak <text> · termux-notification -t <title> -c <text> [--id id] · termux-notification-remove <id> · termux-toast <text>
- termux-location [-p gps|network] [-r once|last] · termux-camera-info · termux-camera-photo [-c 0|1] [file.jpg]
- termux-microphone-record [-f file.m4a] [-l seconds] · termux-sensor -l | -s <name> [-n count]
- termux-contact-list · termux-wifi-connectioninfo · termux-clipboard-get / termux-clipboard-set
- termux-share <file> · termux-open <file|url> (opens it in the right app) · termux-open-url <url>
- termux-telephony-call <number> · termux-sms-send -n <number> <text>
- saturn-apps [name] (apps on this phone) · saturn-open-app <name|package> · saturn-install <file.apk>
- termux-wallpaper -f <image> [-l lock screen] · termux-brightness <0-255|auto> · termux-download [-t title] <url>
- termux-media-scan <file> (show new photos/music in Gallery) · termux-media-player play <file>|pause|resume|stop|info
- termux-setup-storage: links the phone's folders into ~/storage (shared, downloads, dcim, pictures, music,
  movies, documents) once the user allows "All files access". Run it first when asked to work with the
  phone's own files; if it says the user must allow it, tell them and stop.
- saturn-allow-network: asks Android for local network access (see below).

Notes:
- saturn-install, termux-brightness, termux-setup-storage and saturn-allow-network open an Android screen
  where the user confirms; say so instead of retrying in a loop.
- Photos and recordings without a file name are saved to the artifacts folder; the path is printed.
- To silence the phone use `termux-volume ring 0` (and notification 0); to unmute set them back up (e.g. 10).
  Unmuting needs the user's "Do Not Disturb access" (Settings → Permissions); when scheduling an unmute,
  test it right away (or check with the user) so it doesn't fail silently later.
- termux-telephony-call and termux-sms-send only open the dialer / messaging app filled in: the user
  presses call or send themselves; say so.
- The first use of the camera, microphone, location, contacts or local network shows an Android permission
  prompt to the user (Saturn must be open on screen).

## Local network and adb
On Android 17+, Saturn can't reach other devices on the Wi-Fi (another phone, a dev server, a printer, adb
over Wi-Fi) until the user allows "Local network". Run `saturn-allow-network` first: it shows Android's
prompt, or says it's already allowed. Loopback (127.0.0.1, localhost) always works.

adb: `apk add android-tools` installs it (Saturn's Alpine Linux).
- Another device with Wireless debugging on: the user reads "IP address & port" and, for a first pairing,
  "Pair device with pairing code" (a different port and a 6-digit code) from that device's Developer options.
  `adb pair <ip>:<pair-port> <code>`, then `adb connect <ip>:<port>`, then `adb devices`.
- This same phone: same steps with its own Wireless debugging screen (the user has to switch between Saturn
  and Settings, and the pairing code dialog closes when they leave it, so split screen or a quick switch helps).
  127.0.0.1:<port> works for connect once paired.
- Ports change whenever Wireless debugging is turned off and on; ask for the new one rather than guessing.
  mDNS discovery (`adb mdns services`) often doesn't work from an app; ask the user for IP and port.
- `adb install app.apk`, `adb shell …`, `adb logcat -d | tail` work as usual once connected.

## Scheduling (timers, reminders, cron)
To do something later or repeatedly, use `saturn-schedule`: it sets an Android alarm that runs even when
Saturn is closed. Never use `sleep` or background loops for this.
    saturn-schedule in 10m -- termux-torch off
    saturn-schedule at 07:30 -- termux-notification -t "Wake up" -c "Morning!"
    saturn-schedule cron "0 9 * * 1-5" --prompt "Summarise today's top tech news into an artifact"
    saturn-schedule list · saturn-schedule rm <id> · saturn-schedule log <id>
    saturn-schedule show <id> · saturn-schedule edit <id> --daily 09:00 --prompt "…" --cap 0.50 --quiet off (only what changes)
`-- <command>` runs a shell command (in the current directory); `--prompt "…"` starts a new Saturn task with
that prompt. Times are the phone's local time. Tell the user what you scheduled and when.

## GitHub
`gh` (GitHub's CLI) is available (the first run downloads it, about 14 MB). If the user signed in
(Settings → GitHub; check with `gh auth status`), you can clone, commit, push, and open pull requests and
issues (`gh repo clone`, `git push`, `gh pr create`). git is already set up to push with that account.
Never print tokens.

## The user's computers
Computers the user added in Settings → Your computers are ssh hosts in ~/.ssh/config (see its Host lines).
Run commands on one with `ssh <name> '<command>'` (non-interactive, no tty; quote carefully). Work in the
project folder the user names; ask before deleting or overwriting anything there. If ssh fails, tell the
user what the error says (the computer may be off, asleep, or on another network).

## Using other apps
If an MCP server named "phone" is connected (the separate Phone Control app), its phone_* tools let you read
the screen and tap/type in other apps. Use them only when the user asks you to do something in another
app; follow that server's instructions and respect every refusal.
