# Soul Launcher

[![Release](https://img.shields.io/github/v/release/unmid/SoulLauncher)](https://github.com/unmid/SoulLauncher/releases)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Windows-0078D6)](https://github.com/unmid/SoulLauncher/releases)

A fast, lightweight Minecraft launcher for Windows. Every Minecraft setup lives in its own isolated **Space** — one version, one loader, its own mods, worlds, and settings — and categories keep servers and settings in sync between Spaces that play together.

Built with Tauri 2, React 19, Rust, and Vite. On a normal gaming PC it idles at roughly **125 MB of RAM**, so your memory stays with the game.

> **Beta.** It runs well day to day, but there are rough edges. Bug reports with logs and steps are genuinely useful — see [Feedback](#feedback).

**Website:** [unmid.github.io/SoulLauncher](https://unmid.github.io/SoulLauncher) · **Download:** [latest release](https://github.com/unmid/SoulLauncher/releases)

## Download

Get `SoulLauncher-Setup.exe` from the [release page](https://github.com/unmid/SoulLauncher/releases) and run it. Installed copies update themselves.

Windows SmartScreen will warn you once: the beta is not code-signed, so Windows has no reputation to check against. Choose **More info** → **Run anyway**, or build it yourself from this repository — same bytes, your machine.

## What it does

- **Isolated Spaces.** Each Space is one Minecraft version with its own loader, mods, worlds, and settings. A broken 1.8.9 Forge experiment cannot touch your Fabric world. Vanilla, Fabric, Quilt, Forge, NeoForge, OptiFine, and client builds all mix freely.
- **Categories that sync themselves.** Group Spaces that play together. Each category owns one shared `servers.dat` and `options.txt` (real OS symlinks, with a copy fallback). Add a server in-game on one Space and every member of the category has it. There is no manual "manage servers" screen — the game files are the source of truth.
- **Installs itself.** Java, libraries, assets, natives, and loaders download and verify automatically. Progress shows on the Space card.
- **Content browsing with version honesty.** Modrinth and CurseForge search resolves files for your exact Minecraft version and loader. When nothing compatible exists, it says so instead of quietly installing the wrong file.
- **Modpacks become their own Space.** `.mrpack` and CurseForge zips install as a new Space instead of merging blindly into what you already had.
- **Microsoft sign-in** through the official flow, plus offline accounts, skin preview/upload, a list of your old skins to change back to, and cape selection. Without internet your Spaces still start and your skin still shows.
- **Cosmetics and friends.** 151 capes, hats, masks, wings, auras and badges, worn in Soul Client 1.8.9 and seen by everyone else who uses it. Official Minecraft capes are in the same Locker: everybody sees those, and a Soul cape goes over them for Soul Client players only. An hour of play earns 10 Soul Coins to buy them, for yourself or as a gift for a friend, and a daily wheel has a 0.1% chance of one that is not for sale. Friends see how long you have been online, what you play and your last games, can invite each other to servers, and can send each other a whole Space: the mod list travels, the files come from Modrinth and CurseForge. Requests, invites and the friend list are in the launcher, not in the game. Optional: works with a Microsoft account or an offline name and password, and is off until you turn it on.
- **No telemetry.** No ads, no account required for offline play, everything stored locally under `%APPDATA%\SoulLauncher`.

Exported Spaces use `.soulspace.json`. Log file: `%APPDATA%\SoulLauncher\logs\soul.log` (Settings → Logs shows it in-app).

## Fork of OpenLauncher

Soul Launcher is a fork of [OpenLauncher](https://github.com/openlauncherteam/openlauncher). The fork keeps OpenLauncher's official Microsoft sign-in service — which is why the login window says "OpenLauncher"; sign-in tokens pass through that service (see the [privacy policy](PRIVACY.md)) — and rebuilds nearly everything else: isolated Spaces, automatic category sync, the Soul Client build system, content browsing with version honesty, and a new interface. If you used Orbit Launcher, your data folder migrates on first start instead of forcing a redownload.

## Soul Client

**Soul Client 1.8.9** is this project's own PvP client, downloaded from the Home page with one click. It is made of:

- `client/soul-mods/soul-client-189`, our own mod: title screen, HUD with an editor, zoom, look behind, 1.7 animations, motion blur, flat dropped items, hit color, Hypixel quick play and the FPS presets. Right Shift opens its menu in game.
- Public Modrinth mods pinned to exact files: Argentum (the FPS engine, OpenGL only), Argentum Extras, Sarcio, Lomka, Ksyxis, Pylon and the Ornithe libraries.

It runs on [Ornithe](https://ornithemc.net), a Fabric toolchain for old versions. The earlier Fabric packs for newer versions are no longer offered; Spaces made from them keep working.

[`client/packs.json`](client/packs.json) is the list the launcher reads (`versions.json` and the `.zip` packs next to it are for launchers up to 1.0.1, keep them); each entry points at an `.mrpack` in `client/version-<id>/`. Rebuild them with `client/soul-client/build-soul-189.py` (1.8.9) and `build-soul-client.ps1` (the others).

## Soul Online

Cosmetics and friends run over [Epic Online Services](https://dev.epicgames.com/docs), without a server of our own. The code is in `src-tauri/src/social/`; the game talks to the launcher over a local socket. It gets a Minecraft session only when you switch accounts on its home screen.

- **Nobody can pose as you.** Every card is signed with the key Mojang gives the owner of a Minecraft account. A card without a valid signature is ignored. Offline players sign with a key made from their name and password (Argon2id), and their UID is the fingerprint of that key: names can repeat, UIDs can't. There is no way to reset a password.
- **Friends are added by UID** (shown on the Friends page) or by Minecraft name. Requests arrive while both players are online.
- **A shared Space is only a list.** Mods are downloaded from Modrinth or CurseForge, never from the friend. The launcher still says to accept Spaces only from people you trust.
- **Unlocks are kept on your PC.** Edited play time is reset, but without a server a changed client can still cheat. Nothing here has any value beyond looks.
- `scripts/cosmetics.py` draws every cosmetic and writes `public/cosmetics/`, which the launcher, its core and the game all read.
- Your own build needs an Epic product: put `EOS_PRODUCT_ID`, `EOS_CLIENT_ID`, `EOS_CLIENT_SECRET`, `EOS_SANDBOX_ID` and `EOS_DEPLOYMENT_ID` in `src-tauri/secrets.env` (never committed). Without them the pages say the feature isn't available.

## Mod checks

Before a modded Space starts, `src-tauri/src/modfix.rs` reads the metadata inside every jar and repairs what would crash the game: builds for another Minecraft version or loader are swapped, missing libraries are added, the mod loader and Java are raised when a mod needs it. A mod with no matching build is turned off (its file gets `.disabled`) and the reason is shown under Edit > Content > Installed. Twice a day mods also move to their newest matching version; Settings > Performance turns that off.

## Building from source

You need Node.js 22+, Rust stable, and the normal [Tauri 2 Windows prerequisites](https://v2.tauri.app/start/prerequisites/).

```bash
npm ci
npm run build          # frontend
cargo test --workspace # backend tests
npm run tauri dev      # development
npm run tauri build    # full local installer
```

The workspace shares one version across the root `Cargo.toml`, `package.json`, and `src-tauri/tauri.conf.json`. Public clones build without private tokens: features that need a GitHub or CurseForge key degrade gracefully instead of failing the build.

## Repository layout

```text
src/                  React frontend (pages, components, icons, styles)
src-tauri/            Rust backend (install, launch, accounts, content, sync)
public/               fonts, icons, moving backgrounds
client/               Soul Client builds and manifests
serverlist.json       live server list for the Servers page
docs/                 website (GitHub Pages)
home/                 extra hosted pages
```

How the code fits together, briefly: `src-tauri/src/main.rs` is the Tauri command registry; `launch.rs` is the install-and-launch pipeline; `categories.rs` + `servers_dat.rs` implement category sync with real NBT parsing and symlink helpers; `loaders.rs` installs Fabric/Quilt/Forge/NeoForge/OptiFine; `content.rs` handles Modrinth/CurseForge with version honesty; `soulclient.rs` installs this repo's own client builds. On the frontend, `App.jsx` is the shell, `SpaceWizard.jsx` is the New/Edit Space flow, `LibraryPage.jsx` is Spaces plus drag-and-drop categories, `ModsBrowser.jsx` is content search, and `api.js` is the single bridge to the backend.

## Website

The product page lives in [`docs/`](docs/) and is served by GitHub Pages at [unmid.github.io/SoulLauncher](https://unmid.github.io/SoulLauncher) — same dark theme as the app, download button, feature tour, and a live preview of `serverlist.json`. On a fork: Settings → Pages → Deploy from branch → `main` + `/docs`.

## Releases

Windows releases are produced from `v*` tags by [`.github/workflows/release.yml`](.github/workflows/release.yml): NSIS installer, signed Tauri updater artifacts, `latest.json`. Installed copies verify update signatures before installing (public key embedded in the app). The signing key belongs in Actions secrets, never in git.

## Feedback

Beta bug reports belong at [github.com/unmid/SoulLauncher/issues](https://github.com/unmid/SoulLauncher/issues). A useful one has four things:

1. The launcher version (Settings shows it).
2. What you clicked and what you expected.
3. The exact error text, if any.
4. The tail of the log from Settings → Logs.

## Code signing policy

Free code signing provided by [SignPath.io](https://signpath.io), certificate by [SignPath Foundation](https://signpath.org).

- Authors: [@unmid](https://github.com/unmid)
- Reviewers: [@unmid](https://github.com/unmid)
- Approvers: [@unmid](https://github.com/unmid)

[Privacy policy](PRIVACY.md)

## Credits

Paintings on capes come from the Open Access collection of The Metropolitan Museum of Art; see [`scripts/art/README.md`](scripts/art/README.md). The typeface is [Poppins](public/fonts/OFL.txt) (SIL Open Font License).

## License

GPL-3.0-only. See [`LICENSE`](LICENSE).
