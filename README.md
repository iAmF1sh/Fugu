<h1 align="center">
  <img src="docs/header.svg" alt="Fugu" width="323">
</h1>

<p align="center">
  Open-source replacement for Gemini on Android. Summon it by gesture, bring your own API key,<br>
  and it reads the screen and operates your phone. Material 3 Expressive, no account, no analytics.
</p>

<p align="center">
  <img src="docs/banner.svg" alt="Colorful Material 3 shapes with faces look up at the words Android Agent System">
</p>

<p align="center">
  <a href="https://github.com/iAmF1sh/Fugu/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/iAmF1sh/Fugu?style=flat-square"></a>
  <a href="LICENSE"><img alt="License: GPL v3" src="https://img.shields.io/badge/license-GPLv3-blue?style=flat-square"></a>
  <img alt="Android 10 and up" src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-Material_3_Expressive-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white">
</p>

<p align="center">
  <img src="docs/screenshots/chats.png" width="32%" alt="The chat list, each chat with its own icon, color and shape">
  <img src="docs/screenshots/chat-tools.png" width="32%" alt="A reply that checked the weather and searched the web">
  <img src="docs/screenshots/chat-chart.png" width="32%" alt="A chart drawn inside a reply">
</p>
<p align="center">
  <img src="docs/screenshots/assistant.png" width="32%" alt="The assistant sheet opened over a web page, reading the screen and searching for similar pictures">
  <img src="docs/screenshots/models.png" width="32%" alt="Model picker with search and capability filters">
  <img src="docs/screenshots/playground.png" width="32%" alt="The hidden playground, where avatar shapes fall and pile up">
</p>

## What it is

Fugu talks to the model provider you choose and hands the model a set of tools. Ask it to check the weather, read a web page, run a Python script, set a reminder, sort a folder or tap through another app, and it does that on your phone. Every tool has an Off, Ask or Auto switch, and the risky ones ask first by default.

It is only a client. There is no backend, no sign-up and no telemetry. Chats live in a local database, API keys are encrypted with the Android Keystore, and the app talks to your provider directly.

The project is at version 0.4.2, so expect some rough edges. Bug reports are welcome.

## Features

**Providers and models**
- Four native chat API formats: OpenAI-compatible (OpenAI, OpenRouter, Ollama, LM Studio, anything that serves `/chat/completions`), OpenAI Responses, Anthropic Messages and Google Gemini. Voice providers speak ElevenLabs, Gemini and DeepSeek formats too.
- Sign in with a ChatGPT subscription and use it instead of an API key.
- Custom base URL and any number of extra headers for every provider.
- Several API keys per provider: bad keys get parked for a while and the next one is used.
- Live model list from the provider, cached on the device, with search and filters for vision, reasoning and image output.
- Streaming in all formats, including tool calls and token usage.
- Reasoning effort per chat, including Max: the model's thinking shown in a collapsible block. Signed thinking blocks from Anthropic, thought signatures from Gemini and `reasoning_details` from OpenAI-format servers are kept and sent back while the model works through tool calls.
- Prompt caching for Claude models, image output for models that can draw, and image generation through the official OpenAI image tool.

**Chats**
- Folders, archive, a trash that empties after 30 days, swipe actions you can change, and long-press or drag to select many chats.
- Search across titles and message text, with highlighted snippets that jump to the message.
- After the first reply a chat gets a title, an icon, a color and a shape (41 icons, 12 colors, 16 shapes). Change them any time or turn automatic naming off.
- Pinned messages and an optional header style: compact, with the season decoration, or classic.
- Replies keep streaming in the background when you leave the app, and the notification has a Stop button.
- Drafts per chat, regenerate, and attachments: images are resized, text files are inlined.
- Markdown with highlighted code, charts and flow diagrams drawn in the chat, quick-reply chips, and source pills with favicons.
- Quote pills: select text in a message and quote it in the next one.
- Media inline in replies: pictures, video and audio play in the chat, a viewer opens them full screen.
- Messages sent while a reply is running wait in a queue and go out in order.
- Long chats can be compacted into a summary, and a chat can be reverted to an earlier message.
- Files the model edits are recorded per reply: review the changes and undo or restore them.
- Incognito chats that leave nothing behind: they vanish when you leave, and can be hidden from screenshots.
- Links to files and other chats inside a reply open a document viewer or the chat.
- Share plain text and files into Fugu from other apps to start a chat.
- The compact header can get a seasonal decoration: snow, leaves or petals, auto by season or off.
- A usage screen with spending and tokens by model, day, week, month or all time.

**Agents**
- Make as many agents as you like. Each one has a name, a system prompt, an avatar shape and color (36 shapes, 12 colors), its own tool permissions and, if you add a voice provider, its own voice. One agent is the default for new chats and every chat remembers its own.
- Prompts accept placeholders: `{agent_name}`, `{date}`, `{time}`, `{weekday}`, `{timezone}`, `{device}`, `{android}`, `{battery}` and `{locale}`.
- The avatar is a small animated character. It morphs through the agent's shapes while it works, blinks, follows what you type and reacts when poked. A hidden playground lets you throw the shapes around with real physics.

<p align="center">
  <img src="docs/screenshots/agents.png" width="24%" alt="The agent list with Assistant, Coder, Chef and Tutor">
  <img src="docs/screenshots/editor-assistant.png" width="24%" alt="The agent editor for Assistant, with a name field and a grid of avatar shapes">
  <img src="docs/screenshots/editor-tutor.png" width="24%" alt="The agent editor for Tutor, with a four-leaf clover avatar in mint">
  <img src="docs/screenshots/editor-chef.png" width="24%" alt="The agent editor for Chef, with a flower avatar in peach">
</p>

**Tools**

35 built-in tools plus any number of [MCP](https://modelcontextprotocol.io) servers and skills. Each tool is Off, Ask or Auto, globally in Settings and per agent in the agent editor. An Ask tool pauses the reply and shows a card with the arguments: Allow, Deny, or Always allow in this session. A notification asks if the app is in the background.

<details>
<summary>All built-in tools</summary>

| Tool | What it does | Default |
|---|---|---|
| `web_search` | Search through DuckDuckGo (default), SearXNG, the Brave API or any JSON search API you describe yourself, with ready templates for Exa, Tavily and Keenable | Auto |
| `read_webpage` | Read a page as clean text through Jina Reader (default), directly or a reader of your own | Auto |
| `get_weather` | Current weather and a 1 to 7 day forecast from Open-Meteo | Auto |
| `read_screen` | Text of the app the assistant overlay was opened over | Auto |
| `phone_screen` | The live screen as a numbered list of elements, through the accessibility service | Auto |
| `phone_screenshot` | A picture of the screen, or part of it, and its text | Auto |
| `phone_action` | Tap, type, scroll, swipe, press system keys, open apps | Ask |
| `phone_handoff` | Asks you to unlock the phone, use a fingerprint or enter a code | Auto |
| `show_ui` | Quick-reply chips and buttons under an answer | Auto |
| `show_chart` | Line, bar or pie chart drawn in the chat | Auto |
| `show_diagram` | Flow diagram drawn in the chat | Auto |
| `ask_user` | A multiple-choice question that waits for you | Auto |
| `memory_save`, `memory_update`, `memory_delete`, `memory_search` | Manage and search memories | Auto |
| `run_command` | Shell command in the sandbox, Termux, Shizuku or root | Ask |
| `run_python` | Python 3.13 script, standard library only | Ask |
| `list_files`, `read_file` | Browse and read files inside the allowed scope | Auto |
| `write_file` | Write or append text | Ask |
| `send_files` | Show phone files and images in the chat | Auto |
| `set_reminder`, `list_reminders`, `cancel_reminder` | Reminders that notify you and open the chat | Auto |
| `set_alarm`, `set_timer` | Alarm or timer in the system clock app, needs Fugu on screen | Auto |
| `list_chats`, `read_chat`, `search_messages` | Look through your other chats | Auto |
| `export_chat` | Save a chat as a Markdown file | Ask |
| `edit_file` | Change part of a text file | Ask |
| `stop_command` | Stops a shell command that was moved to the background | Auto |
| `todo_write` | A checklist of steps for long tasks | Auto |
| `use_skill` | Loads skill instructions when a request matches | Auto |

Tools that come from MCP servers always start as Ask. Anything longer than the output limit is saved to a file and the tail is shown in the chat.

</details>

**MCP**
- Remote servers over Streamable HTTP, with a bearer token or OAuth (metadata discovery, dynamic client registration, PKCE).
- Server tools show up as `mcp_<server>_<tool>`, server instructions go into the prompt, and elicitation requests appear as forms in the chat.

**Skills**
- Skills are instruction bundles the model loads on demand, through the `use_skill` tool or by typing `/name`.
- Install them from skills.sh, a GitHub repo or folder, a SKILL.md link or a zip file; turn each on or off, delete them, and search installed and catalog skills in one field.

**Device access (optional)**
- Shell modes: sandbox (default, no root), Termux, Shizuku, root or Linux: a bundled Alpine Linux with proot, where you can install apk packages, git, python and node.
- Shell commands that take long move to the background and are reported back when they finish; `stop_command` stops one.
- Phone control through an accessibility service. It reads the screen as numbered elements and refuses to act on Fugu's own screen.
- File scope: the app folder (default), phone storage with All files access, or root.
- Python 3.13 through Chaquopy, bundled, standard library only.

**Memory**
- Two tiers: instant memories are always in the system prompt, long-term ones are searched when needed.
- Keyword search by default, with optional embeddings from Gemini or any OpenAI-compatible `/embeddings` server.
- The model manages memories through tools, and you can add, edit and delete them in Settings.

**Voice and assistant**
- Dictation sends your recording to a transcription endpoint of your choice (OpenAI format, Gemini, ElevenLabs or DeepSeek). Replies can be read aloud with the system voice or a provider voice; every agent can have its own voice.
- Set Fugu as the default digital assistant to open a chat sheet over any app. It can read the text of the app underneath through `read_screen`, take a screenshot or start a new chat from the sheet.
- Phone use shows what the agent is doing: taps, typing, scrolling, with a glowing cursor and a caption panel you can resize, dim or hide.
- Quick settings tiles for a new chat, files and settings.

**Files, look and feel**
- A Files tab with recent media, your uploads, and the files the agent creates or sends.
- Material 3 Expressive with dynamic color on Android 12 and up, a fixed blue palette on Android 10 and 11, the system dark theme, Google Sans, adjustable haptics and predictive back.
- English, Russian, German, Spanish, Portuguese, Vietnamese, Indonesian and Turkish. The language can follow the system or be chosen per app.
- Optional DNS over HTTPS for all network traffic.
- Export and import: chats, settings, memory and skills as a zip file, with or without API keys.

## Install

1. Download `fugu-<version>.apk` from the [latest release](https://github.com/iAmF1sh/Fugu/releases/latest). It needs Android 10 or newer on a 64-bit ARM phone (arm64-v8a).
2. Open the file and allow installs from that app when Android asks.
3. In Settings, open Models and add a provider: choose the API format, paste the base URL (it is prefilled for OpenAI, Anthropic and Gemini) and your key. Then pick a model with the button at the top of a new chat.

If Play Protect stops the install, see [Troubleshooting](#troubleshooting).

Fugu updates itself: it checks GitHub Releases about every 12 hours, offers the new version, downloads the APK in the background and opens the installer. **Check for updates** in About does the same on demand.

To check that an APK is genuine, run `apksigner verify --print-certs fugu-<version>.apk` and compare the SHA-256 digest of the signer certificate with this one:

```
04e18cf783cc9ea2c6d25b26404a3df1a911e40eb0e8cc27afeda3609da3c4da
```

## Troubleshooting

**Play Protect says "App blocked to protect your device"**

Play Protect blocks apps that you download with a browser, a messenger or a file manager when they declare an accessibility service, SMS access or a notification listener, because those permissions are often abused for fraud. The dialog says the app "can request access to sensitive data". Fugu declares an accessibility service for its phone control tools, so it matches the rule.

The service is optional and does nothing until you switch it on in Android's accessibility settings. The block is a blanket rule for those permissions, not a finding about this app. The code is all here, and you can compare the release with the fingerprint above.

To install it anyway, turn off Play Protect's app scanning: open Google Play, tap your profile picture, choose Play Protect, tap the gear and switch off **Scan apps with Play Protect**, then open the APK again. Google recommends keeping Play Protect on, so whether to turn it back on afterwards is your call. If you only pause the scanning instead, Play Protect can scan the app when it resumes and remove it.

**The accessibility switch is greyed out**

Android restricts accessibility for apps that were installed from outside a store. Open App info for Fugu, tap the three dots in the corner, choose **Allow restricted settings**, then switch the service on in Android's accessibility settings.

## Privacy

- No analytics, no crash reporting, no accounts. Chats are stored in a local database on the phone, provider keys (any number per provider) and tool settings are encrypted with an Android Keystore key, and cloud backup is switched off. Incognito chats are kept in memory only and vanish when you leave them.
- Your messages, tool results and attachments go to the provider you configured. Nothing goes to the developer.
- A few tools use public services by default, and each can be changed in Settings: DuckDuckGo for `web_search`, r.jina.ai for `read_webpage` and Open-Meteo for `get_weather`. Source pills load each site's favicon straight from that site. The update check talks to `api.github.com` on launch and when you tap it, and the skills catalog search talks to `skills.sh`. The optional Linux shell downloads its Alpine rootfs from `dl-cdn.alpinelinux.org`.
- Permissions: internet, vibration, microphone (dictation), notifications, exact alarms and boot (reminders), a foreground service (streaming in the background), installing updates (the in-app update download) and biometrics (the assistant lock). Termux commands, All files access and the accessibility service for phone control are optional and stay off until you enable them. The app has no access to location, camera or contacts.

## Build

```bash
git clone https://github.com/iAmF1sh/Fugu.git
cd Fugu
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

You need JDK 17 and the Android SDK with platform 37 (`sdk.dir` in `local.properties`, or `ANDROID_HOME`). The wrapper downloads Gradle 9.8. A Python 3.13 on the path is optional: Chaquopy uses it to precompile bytecode, and the build only prints a warning without it. The debug APK ends up in `app/build/outputs/apk/debug/`.

`assembleRelease` needs your own signing key. Create `keystore/keystore.properties` (git-ignored) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`, where `storeFile` is relative to the project root.

The unit tests run on the JVM and need no device or emulator.

Built with Kotlin, Jetpack Compose, Room, DataStore, OkHttp, Coil, Chaquopy, proot, Shizuku and dyn4j.

## Contributing

Issues and pull requests are welcome. For anything bigger than a small fix, please open an issue first so we can agree on the direction, and run `./gradlew testDebugUnitTest` before you send a change.

## License

GNU General Public License v3.0, see [LICENSE](LICENSE). Vendor logos, the Google Sans font and other third-party assets are listed in [THIRD_PARTY.md](THIRD_PARTY.md). Vendor trademarks belong to their owners.
