# Fijerena User Guide

This guide shows how to start with Fijerena on an Android TV and on a phone. The
[feature reference](FEATURES.md) gives the full details of each screen and setting.

## Install

There are two apps: the **TV app** for a TV or TV box, and the **phone app** for a phone. They are
separate, so you can have both on one device. You need Android 9 or later (see the
[devices it runs on](../../README.md#will-it-run-on-my-device)).

- **With Obtainium** (it tells you when there is an update): add the address
  `https://github.com/mpilasy/fijerena`, with the APK filter `fijerena-phone` for the phone app or
  `fijerena-tv` for the TV app. The badges in the [README](../../README.md#get-the-app) do this for you
  on a phone.
- **From GitHub:** download the APK from the
  [latest release](https://github.com/mpilasy/fijerena/releases/latest) and open it.

## Add Your First Source

Fijerena has no content of its own. It plays the sources that you add:

| Source Type | What It Gives You | What You Need |
|---|---|---|
| **Xtream IPTV** | Live TV, films, TV shows and the guide | The server address, user name and password from your provider |
| **Jellyfin** | Films and TV shows, with your progress kept on the server | Your server's address and a login (or Quick Connect) |
| **Remote M3U** | Live TV, and the video files in the playlist | The playlist's link |

1. Open the app. The first time, it opens **Add Source**.
2. Choose the source type and fill in the fields.
3. Save. The app checks the login first. If the check fails, it tells you why.
4. The first load can take a few minutes for a large catalogue and guide.

To add more sources later, open **Settings → Sources & Guide → Manage Sources**. Details:
[Sources](FEATURES.md#sources).

## Pick a Profile

Each person can have a profile with their own favourites, history, look and filters. An **admin**
profile adds sources and changes the settings of the household. A **child** profile sees only
kids' content and has no Settings. Add a profile in **Settings → Profiles → Add Profile**. Details:
[Profiles](FEATURES.md#profiles).

## Find Your Way Around

- **TV:** use the arrow keys, **OK** and **Back** on your remote. Press **Left** to open the menu
  on the left. It opens Home, Search, Live TV, Films, TV Shows, Sports, your profile and Settings.
  Hold **OK** (or press **Menu**) on an item for more actions.
- **Phone:** the bar at the bottom opens Home and each section. Your profile picture at the top
  opens the profile menu and Settings. Long-press an item for more actions.

Details: [Home](FEATURES.md#home) and [Browsing Across Sources](FEATURES.md#browsing-across-sources).

## Learn More

- **Live TV:** a channel plays in a small player next to the list; select the player for full
  screen. See
  [Live TV](FEATURES.md#live-tv), the [TV Guide](FEATURES.md#tv-guide) and
  [Search the Guide](FEATURES.md#search-the-guide-epg-browser).
- **Films and TV Shows:** details, cast, trailers, resume and watched marks. See
  [Films](FEATURES.md#films), [TV Shows](FEATURES.md#tv-shows) and [Watch State](FEATURES.md#watch-state).
- **Favourites and Recent:** each profile has its own lists. See
  [Virtual Categories](FEATURES.md#virtual-categories) and [Favourite Tags](FEATURES.md#favourite-tags).
- **Search:** type 2 letters or more to find channels, films and shows in all your sources. See
  [Search](FEATURES.md#search).
- **The Player:** controls, audio and subtitle choices, and Night Audio. See
  [Player](FEATURES.md#player).
- **Wishlist and New Episodes:** Home tells you when a title you want or a new episode comes to a
  source. See [Wishlist](FEATURES.md#wishlist) and [New Episodes](FEATURES.md#new-episodes).
- **More details from TMDB:** enter your own free TMDB key in Settings. See
  [Settings](FEATURES.md#settings) → TMDB key.
- **Sports:** follow teams and leagues to see their games and the channels that show them. See
  [Sports](FEATURES.md#sports).
- **Live Sync and Send to TV:** keep your devices the same through a sync server that you host,
  and send a title from the phone to a TV. See [Live Sync](FEATURES.md#live-sync).
- **Back Up and Move to a New Device:** see [Export / Import](FEATURES.md#export--import).
- **Settings:** type a setting's name in the search field at the top of Settings. See
  [Settings](FEATURES.md#settings) and [Themes, Look and Feel, Language](FEATURES.md#themes-look-and-feel-language).

## Problems

- **"Connection Failed" when you save a source:** check the address, user name and password with
  your provider. The message says what went wrong.
- **A channel does not play, or the guide is empty:** check your subscription and your guide
  sources. See [Resilience](FEATURES.md#resilience) and
  [Guide Sources](FEATURES.md#guide-sources-epg-management).
- **Something else is wrong:** **Settings → About → Logs** shows what went wrong. Share the log
  (logins are hidden) when you [open an issue](https://github.com/mpilasy/fijerena/issues).
