# Fijerena User Guide

This guide shows how to start with Fijerena on an Android TV and on a phone. The
[feature reference](FEATURES.md) gives the full details of each screen and setting.

## Install

There are two apps: the TV app for a TV or TV box, and the phone app for a phone. They are
separate, so you can have both on one device. You need Android 9 or later. See the
[devices it runs on](../../README.md#will-it-run-on-my-device).

- With Obtainium, add the address `https://github.com/mpilasy/fijerena`. Use the APK filter
  `fijerena-phone` for the phone app or `fijerena-tv` for the TV app. Obtainium tells you when
  there is an update. On a phone, the badges in the [README](../../README.md#get-the-app) do this
  for you.
- Without Obtainium, download the APK from the
  [latest release](https://github.com/mpilasy/fijerena/releases/latest) on GitHub and open it.

## Add Your First Source

Fijerena has no content of its own. It plays the sources that you add:

| Source Type | What It Gives You | What You Need |
|---|---|---|
| Xtream IPTV | Live TV, films, TV shows and the guide | The server address, user name and password from your provider |
| Jellyfin | Films and TV shows. The server keeps your progress. | Your server's address and a login or Quick Connect |
| Remote M3U | Live TV, and the video files in the playlist | The playlist's link |
| Network share (SMB) | The video files of a share, such as a home NAS, by folder and file name. It has no artwork or plot. | The host and the share name, and a login if the share needs one |
| Local media (phone only) | The video files in folders on the phone, and an optional M3U file. They stay on that phone. | Choose the folders, and the M3U file if you have one |

1. Open the app. The first time, it opens **Add Source**.
2. Choose the source type and fill in the fields.
3. Save. The app checks the login first. If the check fails, the message gives the cause.
4. The first load can take a few minutes for a large catalogue and guide.

To add more sources later, open **Settings → Sources & Guide → Manage Sources**. Details:
[Sources](FEATURES.md#sources).

## Pick a Profile

Each person can have a profile with their own favourites, history, look and filters. An admin
profile adds sources and changes the settings of the household. A child profile sees only
kids' content and has no Settings. To add a profile, open **Settings → Profiles → Add Profile**.
Details: [Profiles](FEATURES.md#profiles).

## Find Your Way Around

- On TV, use the arrow keys, OK and Back on your remote. Press Left to open the menu on the
  left. This menu opens Home, Search, Live TV, Films, TV Shows, Sports, your profile and
  Settings. For more actions on an item, hold OK or press Menu.
- On the phone, the bar at the bottom opens Home and each section. Your profile picture at the
  top opens the profile menu and Settings. For more actions on an item, long-press it.

Details: [Home](FEATURES.md#home) and [Browsing Across Sources](FEATURES.md#browsing-across-sources).

## Learn More

- In Live TV, a channel plays in a small player next to the list. Select the player for full
  screen. See [Live TV](FEATURES.md#live-tv), the [TV Guide](FEATURES.md#tv-guide) and
  [Search the Guide](FEATURES.md#search-the-guide-epg-browser).
- Film and show pages give details, cast and trailers. You can resume a title or mark it
  watched. See [Films](FEATURES.md#films), [TV Shows](FEATURES.md#tv-shows) and
  [Watch State](FEATURES.md#watch-state).
- Each profile has its own Favourites and Recent lists. See
  [Virtual Categories](FEATURES.md#virtual-categories) and [Favourite Tags](FEATURES.md#favourite-tags).
- Search finds channels, films and shows in all your sources. Type 2 letters or more. See
  [Search](FEATURES.md#search).
- The player has controls, audio and subtitle choices, and Night Audio. See
  [Player](FEATURES.md#player).
- Home tells you when a title on your Wishlist comes to a source, and when a source adds a new
  episode. See [Wishlist](FEATURES.md#wishlist) and [New Episodes](FEATURES.md#new-episodes).
- For more details from TMDB, enter your own free TMDB key in Settings. See
  [Settings](FEATURES.md#settings) → TMDB key.
- In Sports, follow teams and leagues to see their games and the channels that show them. See
  [Sports](FEATURES.md#sports).
- Live Sync keeps your devices the same through a sync server that you host. With it, you can
  also use Send to TV to send a title from the phone to a TV. See [Live Sync](FEATURES.md#live-sync).
- To back up your data or move to a new device, see [Export / Import](FEATURES.md#export--import).
- To find a setting, type its name in the search field at the top of Settings. See
  [Settings](FEATURES.md#settings) and [Themes, Look and Feel, Language](FEATURES.md#themes-look-and-feel-language).

## Problems

- If you see "Connection Failed" when you save a source, check the address, user name and
  password with your provider. The message gives the cause.
- If a channel does not play or the guide is empty, check your subscription and your guide
  sources. See [Resilience](FEATURES.md#resilience) and
  [Guide Sources](FEATURES.md#guide-sources-epg-management).
- For other problems, open **Settings → About → Logs** to see what went wrong. Share the log
  when you [open an issue](https://github.com/mpilasy/fijerena/issues). The log hides logins.
