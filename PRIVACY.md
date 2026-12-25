# Privacy Policy for Omnidroid

**Last updated:** December 12, 2026

Omnidroid (“the app”) is developed by Ahmed Abousaif. This policy explains what information the app uses and how it is handled.

## Summary

Omnidroid is built to run locally on your device. It does not require an account to play games, and it does not sell your personal data.

## Information the app uses

### On your device

- **Game library data:** ROM paths, titles, covers, play time, favorites, custom names, and similar library metadata are stored on your device.
- **Save states and save files:** Stored locally unless you enable cloud saves.
- **Settings and preferences:** Stored on your device.
- **Optional profile data:** Gamer tag, avatar, XP, and related profile details stay on your device unless cloud saves sync is enabled.

### Optional cloud saves

If you enable cloud saves (Play builds), the app may sync save files and optional profile data with the cloud provider you choose (for example Google Drive, Dropbox, or OneDrive). That sync uses your account with that provider and is subject to that provider’s privacy policy.

### Network use

The app may use the network to:

- download or update emulation cores
- fetch optional game metadata or trailers
- sync cloud saves when you enable that feature

### Artwork and game information

Games are identified offline from installed game databases. Cover art and requested game details are looked up through the Omnidroid metadata service and IGDB. For a game the app has not matched yet, the service receives its platform, cleaned title, region and file name (never the folder path). Game details are requested by catalog ID only. ROM files, filesystem paths, save data, CRCs and serials are not uploaded by this feature.

To count how many people have each game, the app reports each matched catalog game once per install. The report contains only catalog IDs, with no account, device or install identifier, so the service stores totals and cannot tell who sent them. Reinstalling the app or clearing its data reports the games again.

Accepted game-to-provider associations, public game metadata and artwork references are retained in a shared catalog without an expiry. They are not associated with an Omnidroid account. Failed or ambiguous lookups are remembered temporarily to avoid repeated requests. Submitted names are kept once per game as catalog aliases. The service uses a salted network-address hash for temporary rate limits and keeps aggregate counters. Cover images download directly from IGDB's image servers.

You can restrict background artwork downloads to unmetered networks in Library settings. Text you type into a manual search is not stored by the service; on your device, search results are kept for one day. When you choose a game to fix a match, the app sends the chosen game together with the game's original cleaned title, region and file name, and the service records those names on the chosen game like a library scan. Your choice does not change which game other people are matched to. Additional game information and artwork are provided by [IGDB.com](https://www.igdb.com).

### Manual image search and cheats

Selecting **Search Online** opens Google Images in an in-app browser with the entered search text. Previewing or saving a selected image contacts the website hosting that image. The selected cover is saved locally on your device.

**Find cheats online** retrieves cheat-file lists and selected files from the public Libretro database on GitHub. Game-name matching happens on your device; the game name is not sent in the cheat-list request. Imported codes are saved locally. **Import file** reads the cheat file you choose on your device and sends nothing.

### Problem reports

The app sends a problem report only when you choose **Report a problem** and tap **Send**. The report contains what you write, your device model, processor and memory size, Android and app version, the game and console it is about, and the recent log of the app. File paths, email addresses, network addresses and sign-in details are removed from the log first, and you can read the whole report before sending it. It has no account, device or install identifier.

Reports are stored privately on the Omnidroid website, where only the developer can read them, and are deleted after 90 days. The service uses a salted network-address hash to limit how many reports one network can send. It is not stored with the report.

### Permissions

Permissions are requested only as needed for features such as storage access for your ROM folder, network access, and optional controller or casting features.

## What we do not do

- We do not sell your personal information.
- We do not use your game library for advertising.
- We do not require you to create an Omnidroid account to use the app.

## Children’s privacy

Omnidroid is a general-purpose multi-console emulation platform. Parents and guardians should supervise device and content use as appropriate.

## Changes

This policy may be updated from time to time. The “Last updated” date at the top will change when it does.

## Contact

Questions about this policy: **ahmedehab25299@gmail.com**

Project source: [github.com/Ahmed-Abousaif/Omnidroid](https://github.com/Ahmed-Abousaif/Omnidroid)
