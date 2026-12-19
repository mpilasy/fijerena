# Fijerena — Feature Reference

Fijerena is a native Android media player for Xtream IPTV, Jellyfin, SMB shares, local files and remote M3U playlists. It runs on phones and tablets (`:mobile`) and on Android TV (`:tv`), for example NVIDIA Shield, Chromecast with Google TV and Sony Bravia. This file describes what the user sees. [DESIGN.md](../developer/DESIGN.md) gives the architecture and file maps. [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md) gives the screens and the back-stack rules.

---

## Sources

| Source | Live TV | Films | TV Shows | Search | Progress sync | Auth |
|--------|---------|--------|----------|--------|---------------|------|
| Xtream | Yes | Yes | Yes | Local catalogue | No | Username/password |
| Jellyfin | No | Yes | Yes | Local catalogue (the server, before the first sync) | Yes | Username/password or Quick Connect |
| SMB | No | Yes | No | Filename | No | Optional |
| Local (phone only) | With an M3U file | Yes | No | Filename | No | No |
| Remote M3U | Yes | Playlist entries that are video files | No | Title match | No | No |

Add Source offers SMB on Android TV and phones, with Host, Share name (the share name such as `media`, or a folder inside it such as `media/movies`), an optional Domain (default `WORKGROUP`) and optional credentials. The Anonymous check box hides the username and password and connects as a guest. SMB sources sync across your devices. Local sources are for phones only. You pick video folders and an optional M3U file in **Add Source**. They stay on that phone: they do not sync, export or go to Send to TV. Subtitle files next to a video (`.srt`, `.ass`, `.ssa`, `.vtt`, with the same name, or the name plus a language such as `.en.srt`) appear in the player next to the embedded tracks. If the phone loses access to some Local folders or files, the source still opens with the ones that work and shows a notice: choose the others again in **Edit Source**. If the phone cannot read any of them, the source says so. You cannot change the type of a saved source.

SMB and Local sources work on filenames only. They do no title identification at all: folders show as categories and video files show by filename, with no TMDB lookup, no artwork or plot matching, and no show or episode grouping. Both skip folders whose name starts with a symbol other than `_` (such as `.thumbnails`, `#recycle`, `@eaDir`, `$RECYCLE.BIN`, `[Kids]` or `(2019) Films`), the system folders `System Volume Information`, `lost+found` and `__MACOSX`, and hidden files that start with a dot. Rename a folder to start with a letter, a digit or `_` to see it.

When the device has no source, the app opens on **Add Source** for an admin. Other profiles see Home's message. See [Home](#home) → No rows.

Save checks the login first. If the check fails, "Connection Failed" gives the cause in plain words, never as an HTTP code. The causes are: login refused, nothing at this address, not an M3U playlist, server problem, or no connection. **Go back** is the main action and has focus on TV. **Save anyway** is the secondary action. Guide errors use the same words.

Each text field shows the keyboard for its content:

- Addresses: the URL keyboard, without autocorrect.
- User names: the email keyboard.
- Passwords and keys: the password keyboard.
- Names: capitalised words.
- The guide's time offset: the phone pad.

To manage sources, open Settings → Sources & Guide → **Manage Sources**. There you can add, edit, copy and delete sources and set their guide sources. There is no "source in use". Each profile has its sources (a profile's page → **Sources ›**). Home, the sections, Search and the lists show all of them. See [Browsing across sources](#browsing-across-sources). A new source is on for the profile in use.

One Jellyfin login serves each source. An admin signs in a Jellyfin source one time for the full household, in Add Source or Edit Source. The login stays with the source. All profiles that have the source use that Jellyfin user. Thus they share its watch history, progress, watched marks and favourites on the server. Edit Source tells you this. Content filters still hide libraries for each profile. Live sync sends the login with the source, encrypted, so other devices sign in by themselves. A Quick Connect source has no password. For such a source, live sync sends its Jellyfin session instead, also encrypted, and the other devices use it. See Jellyfin Quick Connect below. A newer sign-in, with Quick Connect or a password, replaces the old one on every device.

A device that is still signed in does not use the password. Thus a wrong password can stay unseen until a device must sign in. When the Jellyfin server refuses the saved password, a pop-up over any screen says "<Source> Refused the Password". A disabled account does not cause this pop-up.

- For an Admin, **Enter Password** opens Edit Source after the Admin PIN. The password field is empty and has focus. Save checks the password, and live sync sends it to the other devices.
- Other profiles read "Ask an admin to enter the password again."
- **Not Now** hides the pop-up for that source until the source signs in, its login changes or the app restarts.
- The pop-up does not show while Edit Source is open.
- Xtream gets no pop-up, because an Xtream server also refuses an expired account.
- A Quick Connect source has no password. For it, the pop-up says "<Source> Refused the Sign-In" and asks you to sign in again with Quick Connect in Edit Source. An Admin gets an **Edit Source** button. The device sends no sign-in to the server.

Jellyfin Quick Connect: in Add Source, choose **Use Quick Connect** instead of a password. Then approve the 6-digit code in Jellyfin's web UI or in another client. The app keeps no password. Live sync sends the Quick Connect session with the source, encrypted. The session holds the token and the Jellyfin user. Thus every device of the household uses it. A device that has its own session keeps it. The other devices send the device id of the device that signed in, so Jellyfin shows one device for all of them. Thus, when you revoke that device in Jellyfin, every device signs out. Each device then shows the pop-up above until an admin signs in again.

---

## Home

On TV, Live TV, Films and TV Shows are on the navigation rail. Films and TV Shows merge the profile's Xtream and Jellyfin sources. Live TV merges its Xtream sources and shows only when one of them has channels. With only one section, the app opens that section at launch. Home opens on the first Continue Watching card, else on the first channel. With no row at all, it opens on the rail.

On TV, **Recent Channels** shows the last channel watched ("Last watched") first, then the Recent channels. Each channel shows one time, at most 20. **Favourite Channels** comes next. When the guide has the channel, both rows show "4m left • Now: <programme>" and a progress bar. See [Live TV](#live-tv). OK opens the channel's preview. In full screen, Up and Down zap through the card's own list, and Back returns to Home. Hold OK or press Menu to open the card's menu. The favourite toggle is first. Remove from Recent or Remove from Favourites is last, with Undo. See Removing on TV.

The rows on Home are the same on TV and on the phone. Continue Watching comes first, then **Recent Channels**. Then each section has a group of rows on a faint tint of the section's colour. A row shows only when it has a card:

- Channels: **Upcoming Games** (see [Sports](#sports)), then Favourite Channels.
- TV Shows: **New Episodes** (see [New Episodes](#new-episodes)), Favourite Shows, the Wishlist's shows, then Trending, Popular and Top Rated Shows.
- Films: the same rows for films.

Focus starts on a Wishlist or New Episodes banner, else on the first card. Home from the rail also opens on that first card. Back from a card's screen puts focus on that card again. A row scrolls only when the focused card is off screen. It then brings the card in at the row's end. **Favourite Films** and **Favourite Shows** list the profile's favourites by name. OK opens the film's details or the show's episodes.

The TMDB chart rows are Trending, Popular and Top Rated. They show the chart's titles that the profile's sources have, at most 20, in chart order. Each title opens on its own source. The rows need a TMDB key and the **TMDB Charts** switch on (Settings → Sources & Guide). A child profile gets the kids' charts. See TMDB Charts. The chart rows load after the other rows and never slow Home. They take first focus only when Home has no other row. Hold OK or press Menu for the favourite toggle and Mark watched (a film) or Mark show as watched (a show). These rows have no removal. On the phone, a long-press gives the favourite toggle only.

Each Trending row has an eye-icon switch after its title. The icon is struck out when the switch is off, and filled in the accent colour when it is on. The label of the switch gives the state: **Titles not in your sources: Off** or **On**. On TV the label shows on focus. On the phone it shows in a tooltip on long-press. When the switch is on, the row shows the chart's first 20 titles in TMDB's order. A title that no source has is a TMDB-only card, marked Not available. This card opens the title's TMDB page, which has Add to Wishlist. The card has no menu. The switch is per profile, synced and off by default. The Charts lists follow it. A Trending row shows even when the sources have none of its titles. On TV:

- Up or Down into the row goes to its first title, never to the switch.
- Left from the first title goes to the switch.
- Right or Down from the switch goes to the titles.
- Left from the switch goes to the rail.

Continue Watching, Channels and the favourite rows cover all the profile's Xtream sources. Continue Watching and the film and show rows also cover its Jellyfin sources. The Jellyfin favourites and Continue Watching come from the server. Each card acts on its own source. When the profile has more than one source, each card shows its source's name on a badge.

A source status line shows under the app name (TV) or the tab's name (phone). It covers the sources that sync a catalogue, Xtream and Jellyfin:

- "Updating…", or "Updating 1 of 3…" with several sources. When the app knows the count, it adds a running count: "Loading channels… 1 200", then films, then shows. A Jellyfin show's episodes count with the shows.
- Else "Update failed", or "1 failed" with several sources.
- Else, for an admin only, "Updated <how long ago>" for the oldest update.
- Nothing when no source syncs, for example with only M3U, SMB or local folders.

A Jellyfin source copies its films, shows and every episode to the device. It does this at once when you add it, with a password or Quick Connect. Then it syncs on the same schedule as the Xtream sources, and when you press **Sync Now** in Edit Source. The sync keeps the film and show libraries. A library of both kinds gives both. It leaves out Live TV, collections, playlists, music, photos, books, home videos and music videos. A later sync gets only what changed on the server since the last sync. It finds removed titles and titles moved to another library. Each week, and after the server address or the user changes, the sync is a full one. A server that lists nothing removes nothing. Your Sources shows the film and show counts of the source. Watch history and favourites still come from the server. These titles are in the merged lists and in Search. See [Browsing across sources](#browsing-across-sources).

OK or a tap on the status line opens **Your Sources**. On TV the line takes focus only when it has text. Your Sources shows each source's status. After a failure, it shows the cause. A Nerd also sees the raw detail.

While Home loads for the first time (at app start or after a profile switch), shimmer rows show. When the rows are ready, they all show together, so no row jumps. When you return to Home, the rows show immediately. An Xtream source's first catalogue sync starts when you save the source. During this sync, a TV Home with no row says "Still loading your library…". An empty phone list says the same instead of "No films in this category".

When a profile has no Xtream or Jellyfin source, Home says "Pick a source to browse." with a **Browse <source>** button for each source. On the phone this message shows on the tab root, with no bottom bar. With no source at all, Home says "This profile has no source yet." with **Add Source**. A profile that is not an admin reads "… Ask a grown-up to add one." with no button.

The TV Home backdrop is a blurred wash of the focused card's art. A film's or show's picture also shows sharp at the top right, and crossfades between titles. With no card in focus, the backdrop shows the last-played poster.

Frosted glass: on a phone with Android 12 or later, the bottom bar, sheets and dialogs frost the list that scrolls under them. The colours of the list show through. On TV, and on phones with Android 9 to 11, glass panels show a blurred view of the backdrop picture behind them, under the theme's glass colour. On TV, the sources line at the top of Home is such a panel. The picture changes a moment after focus stops on a title. Before Android 12, that same blurred picture is the backdrop's wash. Panels over a playing video keep the plain glass colour, because video cannot be frosted. These panels are the player controls, Up Next and the channel toast.

**Show Clock** (Settings → This Device) shows the time at the top right of each screen, except in full-screen playback. The setting is for this device only. It is on by default on TV and off on a phone, and it is not synced or exported. The clock uses the system 12/24 h setting and the accent colour. The date shows under the time ("Tue 1 Dec"), in the app language. On TV, **Clock Background** (Settings → This Device) sets the backing plate for both the screens' clock and the player's top-of-hour clock. The choices are None, Light (the default, a 30 % tint), Medium (a 50 % tint) and Glass. On the phone, the clock is under the status bar on each screen that has a top bar. A soft halo keeps the clock readable on bright art. A screen reader reads the time and the date. Full screen, picture-in-picture and a full-screen phone dock show only the clock of the player controls. That clock shows the time only and is always on. The clock shows for all profiles, child profiles too.

**Show Key Input** (TV) helps when D-pad presses seem to go missing. The setting is in Settings → This Device. It is for this device only, off by default, and not synced or exported. When you turn it on, it asks for how long: 5, 10 (the default), 30 or 60 minutes. Each screen, full-screen playback too, then shows the last 10 keys at the top right, below the clock. The panel uses the theme's background at 50 %. Each key shows for 30 seconds with:

- the time, to the millisecond
- the key name (KEYCODE_…)
- DOWN or UP
- the repeat count
- for a DOWN, "NOT handled" when the press did nothing.

All keys show. Keys pressed in a dialog show after the dialog closes. The list takes no focus. A key that never reached the app does not show. The switch turns off at the end time, also after a restart.

On the phone, a floating bottom bar holds the tabs. It is slightly transparent, its corners come from Look and Feel, and the tab in use is on an accent pill. The bar has **Home**, a tab for each section that the profile's sources have, and **Sports**. Live TV shows only when a source has channels. Sports shows only while the profile follows a team or a league. See [Sports](#sports). Under 380 dp wide, the bar shows icons only. A long-press shows the name in a tooltip. The bar shows in the tabs and in Settings. It does not show in the player, in Add Source, in Edit Source or on a profile's page.

Each tab's header has these items:

- The **profile avatar**, with a gear badge and the tooltip "Switch profile (<name>)".
- The section's name and the status line.
- Search the guide, on Home and Live TV, when the index is ready.
- Search. On Home it searches all content. On a section it searches that section, with an "All Content" chip.

The avatar's menu switches the profile and opens **Settings**. Back from Settings returns to the tab. The menu also has a **Browse <source>** row for each M3U, SMB or local source.

The phone's **Home** has the rows of TV Home at phone size, in the same order. An empty row does not show. There are no favourite-category rows. Recent Channels shows what is on now after the time left, with a bar under the logo. A card opens inside the Home tab, as the lists open it. The rows load again each time you return.

Home's cards show the clean title, then the source's badge (for a Nerd) and the rating ("BEA ★ 7.8"). A rating of 0 does not show. The cards show no tags. Film and show cards in the favourite, Wishlist and chart rows are 2:3 posters with two-line titles. About three and a half posters fit on a phone screen. An actor's rows, More Like This and a film's collection also use poster cards. Continue Watching keeps 16:9 cards with a progress bar. Channel rows keep logo cards. An empty Recent row says "What you watch shows up here.". An empty Favourites row tells you how to add a favourite.

A list icon before a section's category chips opens **All Categories**. This screen has a **Find a category** field that matches any part of the name.

Each section tab opens on Recent, newest first. Live TV docks the last channel. Each tab keeps its place when you switch tabs. A tap on the tab that is open goes to its start. The app opens on the last tab used by the profile, or on Home at the first launch. Back on a tab's start goes to Home. Back on Home does nothing, so Back never closes the app. On TV, Back on Home and on the launch profile picker also does nothing.

The TV navigation rail is a line of faint icons on the left edge. It has these items:

- your profile, Home and Search. A child profile's rail has only these three.
- Live TV, Films and TV Shows, for the sections that the sources have
- Sports, while the Sports switch of the Admin settings is on. A child does not get it.
- **Browse <source>** for each M3U, SMB or local source
- Settings. A child does not get it.

Left from the leftmost item opens the rail with names. A section opens where you left it. The section that you are in goes to its start. Right returns to the screen. Back at a section's start opens the rail, and Back again goes to Home. Search on the rail searches the current section. The player and the Live TV preview have no rail. The first time, the rail opens by itself with "Press Left for sections". See [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md) → Back-Stack Rules.

### Browsing Across Sources

Films and TV Shows show, in one list, the categories of all the profile's Xtream sources and the libraries of its Jellyfin sources. Live TV shows the categories of its Xtream sources. Jellyfin has no Live TV in the app. Each list is in source order, which is the profile's order. The list comes under the merged virtual lists: Recent, Favourites, Favourite Categories and Recent Categories. For a Nerd with more than one source, each category and each virtual-list row shows its source's name on a badge. The TV header also names the source of the selected category.

Each source keeps its own hidden categories. A category, channel or title stays on its own source. This applies to stars, progress, watched checks, Now lines, the TV Guide, Refresh, and Live TV's preview, dock, zap and Start over. There is one exception: a film or episode watched on one Xtream source also shows its watched check on the copies of the other Xtream sources. See [Watch State](#watch-state). The same item on two sources shows as two rows. Favourite Categories lists the starred categories of all sources.

A source that is not logged in yet shows its saved categories immediately. A source with nothing saved that does not answer in time is left out. The section shows an error only when no source loads. A Nerd then sees the error of each source. When you turn a source on or off, or add or delete one, every merged list, Home row, tab, Search and Manage Sources changes immediately.

On TV, CH+ / CH- and Page Up / Page Down move focus one screen up or down in long lists. This applies to channel, film, show and category lists and to the Live TV panel.

An expiry banner shows when an Xtream source of the profile expires in 7 days or fewer, or has expired. It is a slim red strip under the header of Live TV, Films and TV Shows, on TV and on the phone. Examples: "panel-d expires in 5 days", "… expires tomorrow", "… expires today", "… expired 2 days ago". On TV the banner takes no focus. On the phone it hides with the chips while a preview is docked.

Jellyfin sources are in the merged Films, TV Shows, Search and Home rows. These come from the copy that the catalogue sync keeps on the device. A title on Jellyfin and on an Xtream source shows twice, each with its source badge. Recent and Favourites also show the lists of the Jellyfin server. A server that does not answer adds nothing.

- In TV Shows Recent, a show that you watch on Jellyfin shows as one row for the show, also with only an episode in progress. The row takes the time when its last episode was played, and opens the show on that episode.
- In the Films and TV Shows lists, the rows of Jellyfin titles show the server's progress bars and watched checks. A show's bar is its share of watched episodes. The bars come after the rows show. The list waits at most 8 seconds for them, and a server that does not answer gives no bars.
- Search results show no progress bars, for any source.
- A Jellyfin source has no **Browse <source>** entry.

M3U, SMB and local sources are not in the merged lists, Search or the merged history. Each of them gets a **Browse <source>** entry that opens that source's own section. On TV the entry is a rail item. On the phone it is a row in the avatar menu. When the source has several sections, a dialog asks which one.

**Continue Watching** shows Films and TV Shows together, with one card for each show. The card shows the first of these that applies:

1. the episode to resume
2. the next unwatched episode ("Up next"). An episode watched in another language or quality, or on another of the profile's Xtream sources, counts as watched.
3. the first unwatched episode
4. the first episode, so a finished show stays.

This also works for shows watched on another device. Films show only while you are part way through them.

For Jellyfin, the row shows the server's resume list: a film, or one card for each show with its newest episode in progress. The cards merge with the others by the time last played. Home shows the cards of the server's last answer at once. The device keeps these for each profile. When the server answers, Home changes them. A server that is down or slow keeps the last cards. Jellyfin cards have no "Up next" yet. When you mark a Jellyfin film watched from its card, there is no Undo, because the server cleared its resume point.

---

## Live TV

Live TV shows channels by category from all the profile's Xtream sources. See [Browsing across sources](#browsing-across-sources). It also has the lists under [Virtual categories](#virtual-categories). A channel always plays beside the list, on the same player as full screen. Thus going to full screen and back never restarts the stream.

On TV:

- Live TV opens the preview on the last channel watched, else the browse screen. When you come back, it opens as you left it.
- In browse, OK opens the preview on a channel.
- In the preview, moving focus never changes the channel. OK on another row plays that channel. A tuning ring with the logo shows until it plays. OK on the playing row goes full screen when the channel has a picture. Back while tuning leaves immediately.
- Below the video are the name, the category, Now / Next with progress, and the key hints "[OK] Play [OK again] Full screen [Hold OK] Options". See Key hints on TV.
- The panel beside the video has tabs for the category, Recent and Favourites, and Refresh. Up and Down in full screen zap through the list of the tab. Left and Right switch tabs from anywhere in the list.
- Back goes from full screen to the preview, to browse, then to Home.
- When you leave the app, the preview pauses and stops after 30 s. When you return, the channel plays at the live edge, unless you paused it in full screen.

On the phone:

- A tap docks the channel in a mini-player above the list. A tap on the dock goes full screen.
- The dock starts on the channel that you asked for from Search or a guide, else on the last channel.
- Back goes from full screen to the dock, to the list, then out.
- The screen turns with the device while a channel is docked.
- The **Playing** mark follows the channel that plays, also after a zap in full screen.
- While a channel is docked, tabs above the list switch between **Recent**, **Favourites** and the channel's category. The chips hide.

When the load fails, or there is no picture 10 s after you pick the channel, the app says "<channel> is not available right now". This applies on TV and on the phone. On TV, OK goes to the next channel. On the phone, the dock has **Next channel**, and a tap on the same row tries again.

Each channel in Recent and Favourites plays from its own source. On TV, Up and Down in full screen step only through the source of the playing channel, and wrap round in it. On the phone, a swipe zaps in the channel's category. The last channel watched is the newest across all sources.

When the guide has the programme on air, a channel row shows "Now: <programme>" and a thin progress bar with the time left ("4m left", rounded up). This applies on TV and on the phone. The line shows in the Live TV lists, the TV channel panel and over the player, the phone's list, the TV preview and the phone dock. Home's cards show "4m left • Now: <programme>" with the bar under the logo. The line updates each minute. It does not show in the channel sheets of the phone player or in search results.

Search, the TV Guide and Search the guide open Live TV on the selected channel. Back returns to them.

## Films

Films shows films by category from all the profile's Xtream and Jellyfin sources. See [Browsing across sources](#browsing-across-sources). On the phone, a film or show page opens on a full-width backdrop. It is TMDB's backdrop, else the poster. The logo art, else the title, is at the bottom of the backdrop. The clear top bar becomes solid when the backdrop scrolls away.

The page gives the plot, tagline, cast, director, genre, rating, year, duration and the video and audio information. The Details tab adds:

- country, original title, original language, spoken languages and studios, from TMDB, else from the source
- TMDB's keywords
- a link to the title's TMDB page, for every profile. The phone opens it in the browser. The TV shows its QR code.

The page of a film or show that is not in your sources has the same keywords and link. The page also has related titles and the trailer. The trailer is the source's, else TMDB's when there is a TMDB key.

The trailer plays full screen in YouTube's embedded player. It closes at its end or on Back. On TV its title shows for five seconds and while paused. When the source's trailer fails, TMDB's trailer plays. A removed video shows "This trailer is no longer on YouTube". A video that YouTube blocks from other apps opens in the YouTube app. A link that is not to YouTube opens in the browser.

The page has **Play**, or **Resume from …** with **Start over** when progress is saved. Progress is saved from 2 % until the film counts as watched. The Favourite and Watched toggles are beside these buttons. Watched hides the resume bar immediately. On Jellyfin, the mark goes to the Jellyfin server, and the screen reads it back from there. When the server refuses the mark or does not answer, a message says so and nothing changes. Jellyfin clears a title's resume point when you mark it watched or unwatched.

**Stream Name** on the Details tab is a menu when other copies of the title exist on the profile's Xtream or Jellyfin sources. Copies have the same TMDB id and show source badges. A copy on the same source replaces the one on screen. A copy on another source opens on that source, with that source's Play, progress and favourite. The menu shows the catalogue name of the copy on screen ("EN - Dune (2021)"). After a switch, TV focus stays on the menu, else goes to Play. The menu stays usable while the new copy loads.

On an Xtream title, the plot and genres come from TMDB when TMDB has them, in French, else in English. Else they come from the source.

On a child profile, film, show and episode pages show no Video, Audio, Subtitles, Container or bitrate. The Stream Name menu and the TMDB link stay, without source badges. More Like This cards show no language tags.

## TV Shows

TV Shows shows the shows by category from all the profile's Xtream and Jellyfin sources. See [Browsing across sources](#browsing-across-sources). Season tabs are above the episode list. The page opens on the season to resume, else on the first season with an unwatched episode. **Play** and the "Continue Watching" badge go to the first of these: the unfinished last-played episode, the next unwatched episode, the first unwatched episode, or the first episode. A mark as watched is not a play. Episodes show thumbnails, metadata and resume bars. The Details tab adds networks, creators, status, TMDB's season and episode counts, and **Stream Name** as on films.

- The details of an episode have a **Cast** section. On TV they are in the episode panel, and on the phone on the episode page. The section shows **Guest Stars**, then **Show Cast** when there is a TMDB key. Else it shows the source's names as chips. Back from a person page returns to the episode.
- A **New** badge shows on the show and a **New** mark on each new episode. See [New Episodes](#new-episodes).
- For Xtream, the device keeps the episode list until the series changes, you refresh it, or 30 days pass.
- With a TMDB key, episode synopses come from TMDB when the source has none. The player's info panel shows only the episode's own synopsis.
- From 80 % of an episode, the player shows a Next episode button.

**Play Next Episode Automatically** is a profile setting in Settings → Your Profile. It is off by default and works for Xtream and Jellyfin. Near the end of an episode, an "Up next" card shows at the top right over the video: "Up next · S1:E2 · 0:45" with Watch now and Cancel. Under it are the title and synopsis of the next episode. The synopsis has 3 lines on TV and 2 on the phone. On TV it shows only while the card has focus.

- The card shows when the time left is 12 % of the episode or 90 s, whichever is longer, but at most 4 minutes. With an unknown duration, it does not show early. The countdown stops when the video stops.
- **Watch now** plays the next episode. **Cancel** or Back hides the card for this episode.
- With no answer, the next episode plays. At most 4 episodes play in a row like this. After 4 episodes with no key press or touch, the player goes back to the episode list.
- The card is hidden in phone picture-in-picture, and the episodes continue. On TV, the card takes focus on "Watch now", and Down from the player reaches it.
- When the item has a credits segment (see [Skip chip](#skip-chip)), the card shows when the credits start, at most 4 minutes before the end. An item with no segments keeps the rule above.

To mark an episode watched, open its menu. On TV, hold OK or press Menu. On the phone, long-press. The menu has Mark as watched or Mark as unwatched, then Cancel. On Jellyfin, the mark goes to the server, as for films. Both apps use a check in a ring for watched and an empty ring for unwatched.

You can also mark a season or the whole show. For a season, use the menu of its tab (TV) or long-press its chip (phone). For the show, use "Mark show as watched" in the action row. When all episodes are watched, it says "… unwatched".

- This marks the current episodes only. Episodes added later show as unwatched.
- Unwatched keeps the resume positions. Nothing goes into Recent.
- Play moves to the first unwatched episode.
- A show with one season has only the show action.
- A failure gives the cause in plain words.
- On Jellyfin, the app marks each episode on the server, one after the other. When the server refuses one, the app stops there.

"Mark show as watched" (or "… unwatched") is also in the menu of a show's row in the TV Shows lists, Home's Favourite Shows and Search. On TV, hold OK or press Menu. On the phone, swipe right or long-press. When the episode list cannot load, for example offline, a message says so.

## Cast and People

With a TMDB key, the **Cast** tab of a film, show or TMDB page shows the crew first: **Director(s)** for a film, **Created By** for a show, and **Writers** (at most 5). Then it shows the first 10 actors in billing order, each with a photo (or a letter), the name and "as <role>". A show's cast covers all seasons, in two rows: **Show Cast** and **Guest Stars**. When TMDB cannot split them, there is one row. A "+N more" card adds up to 30 more actors for each press. On TV, focus then goes to the first actor added. On TV, the crew names are buttons and the actor cards are a row. On the phone they are chips and a grid. Without TMDB, the source's cast names show as chips.

A person page shows the photo, the name, birth and death, the place of birth and a short biography. OK or a tap shows all the biography. Then come **Films** and **TV Shows** rows with the titles of the person that the profile's sources have, most popular first.

- Actors get their acting credits. Crew get their directing and writing credits.
- Talk, news and reality shows and "Self" roles do not show.
- The rows show at most 50 credits and apply the profile's filters.
- Each card gives the year and the part ("2014 • as Paul") or the job (Director, Writer, Creator).
- Each row has the Trending eye switch ("Titles not in your sources: Off" / "On"). A child profile does not get it. The switch is off each time the page opens. When it is on, the row adds titles that no source has, marked Not available. These open their TMDB page.
- An empty row says "None in your sources".

A show card on a person page gives the episodes and the role ("1 episode · as Merritt Rook"). OK or a tap lists the person's appearances in the show, in an overlay on TV and in a sheet on the phone. The list has each named episode ("S9E17 · Authority") and each season with no named episode ("Season 3"). Specials come last. A line opens the show on that episode or season, but does not play it. A line that the source does not have shows "Not in your source". It opens the season with the note "S9E17 is not in your source".

People data refreshes at most each week. Refresh Charts also clears it.

## Titles

Providers put tags into names ("EN - Breaking Bad", "DE| ZDF HD", "4K-NF - …"). The app shows the clean title with the tags in one small badge ("DE · 4K · Events"). The badge leaves out the code of the row's category, because the films of a "BG - …" category do not all need to say BG. Tags show:

- on the second line of lists and search results
- as pills on poster cards: quality, language, then "+N"
- before the title in the player
- at the top left of More like this posters.

Tags do not show on TV Home cards. Stats for Nerds shows the raw names.

The app reads these tags:

- A code before " - ", ":" or "|": "EN", "DE". Before ":" the code must have only two letters or be a league such as NHL, NFL, NBA, MLB, ATP, WTA, SHL or UFC. Thus "TRON: Legacy" stays whole. On live channels, the text before "|" is the code ("UK-NOWTV", "HINDI"). Two-part codes also count ("BLURAY-DE - ", "IN-TA - "). A repeated code shows one time.
- A picture format at the start or end ("4K - ", "[4K-DV-HDR] - ", "RTL HD", "(FHD HEVC)", "[UHD]", "ᵁᴴᴰ"). There is one badge for each kind, and the highest is kept. The kinds are: 8K, 4K (UHD, 2160p), QHD, FHD (1080p), HD (720p), SD (480p). HEVC (H265). DV, HDR. 50 / 60 fps. LQ / HQ. RAW, 3D and IMAX stay in the title.
- Audio and subtitles in the provider's words ("(FRENCH ENG-SUB)", "VOSTFR", "[MULTI-AUDIO]", "(DUB)", "NAPISY", "sinhronizirano"), and a live timeshift ("+6H").
- A year in brackets. Lists and search show it in the line under the title, with the length and the rating (year · length · rating). The player, posters, TV Home cards and undo messages keep it in the title. Spans ("(2018-2023)") and years without brackets stay in the title.
- An events-only mark: "[LIVE-EVENT]", "(SOLO EVENTOS)", "… EVENTS ONLY" and similar give an "Events" badge.

An episode shows its own name ("Whatever You Do" from "Silo (2023) - S03E04 - Whatever You Do"). When the name only repeats the show and the number, the episode shows no name.

---

## TV Guide

The TV Guide is for Live TV only, when the source has a guide. The guide is XMLTV or the source's own EPG. It opens from a category's TV Guide button, from Search the guide (Recent) or from the Guide button of the TV player. The Recent and Favourites guides merge all the profile's Xtream sources, with source badges on TV. Each row stays on its own source. Category separators (`#### … ####`) are not channels. A source with no channels shows "No channels to show a guide for".

- The header gives the number of channels with listings, the origin of the guide and its update time. With no listings, it says "No listings" and why. After the last listing, it says "Listings end at …".
- A fixed channel column is beside a time grid. The column shows the logo, the clean name and the tag badges. A line marks now. Past programmes are dimmed, and the programme on air is highlighted. The grid opens at now. On TV, now is 30 minutes from the left edge. A short programme shows its start time. An empty channel says "No listings". The listings load one page of channels at a time.
- On TV, the guide has Previous day, Now, Next day, Search and Refresh. OK on a channel opens its preview. OK on a programme opens its details with **Start over** (when archived) and Watch channel. Archived past programmes show a replay mark. Long-press OK or press Menu to open the channel's actions: the favourite toggle and Remove from Recent. For the focus rules, see [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md#tv-focus).
- On the phone, the guide has date tabs and a Now chip. The tabs say Today, Tomorrow, Yesterday, else the date ("Tue 3 Nov"). They go six days ahead, and back as far as the longest archive, at most a week. A tap on a channel docks it. A tap on a programme opens its details with Watch channel and Start over.
- Search opens "Search the Guide", limited to the channels of the guide.

Catch-up (Xtream): some channels have an archive of 1–7 days. On these channels, a past programme, or the programme on air from its start, plays like a film. You can seek and pause. The player shows "CATCH-UP · programme · channel · day time" and Watch live, which goes back to live. Catch-up adds nothing to Recent and saves no position. Start it from the guide or with **Start over** in the live player. With no programme on air, the player offers **Go back 30 minutes** ("Last 30 minutes") instead. Playback continues past the time that you asked for. When the panel cannot give a programme, the app says "This programme is not available to replay". On past days, the source's own guide fills the hours before the XMLTV guide starts. Channel rows show a catch-up badge ("↻ 7d").

## Search

Search covers Live TV, Films and TV Shows together ("ALL", from Home), or one content type (from its category screen). It starts from 2 characters. Results show by content type, under headers that collapse. Categories come first, then items. A channel opens Live TV on that channel, a film opens its details, and a show opens its episodes.

- Type pills (TV and phone): when a search of everything finds more than one kind of result, it shows **All content (n)**, each kind with its count, and **Not in your sources (n)**. A pill shows only that kind. All shows all kinds. On TV, the same pill again also shows all. The list then starts again at its top. TV and phone share the choice.
- Recent searches show before you type, for each profile. The bin asks "Clear Recent Searches?" and Cancel has focus. On TV, focus then goes to the field. Search the guide does the same.
- While the search runs, a spinner shows "Searching…". The prompt and "no results" use the empty-state layout.
- Each word matches the start of a word in the name ("har pot" finds Harry Potter). On Xtream and Jellyfin sources, a quoted word matches as a whole word, and quoted words match in order. For example, `"la" land` finds La La Land but not TV LAND. A single quote inside a word is an apostrophe ("don't"). In Films or TV Shows, a number first finds the title with that TMDB id (`9322`), then the titles that contain the number. Thus "1917" still finds the film.

A filter icon narrows the Catalogue results. On the phone it is in the field. On TV it is at the end of the type pills, and OK opens a dialog. Each choice shows its count.

- **Source** takes one choice: **All sources (n)**, then each source by name. It shows for Nerd profiles only, when the results come from two or more sources. When you choose one source, the results lose their source badges, and "Not in your sources" is hidden.
- **Decade** takes several choices, newest first. It uses the release date, else the year in the name ("Dune (2021)").
- **Genre** takes several choices, the genre with the most results first. It uses the genre text of the source ("Drama, Crime"), split into genres. The same genre in another language is a separate choice. Most providers give no genre for films in their lists. Thus a genre choice leaves those films out.
- **Language** and **Region** take several choices each, the most results first. They use the code in front of the name ("EN - Dune", "GR| …", "SC-DO - …"). A language code gives a language, named in the app language (EN English, GER German). A country with one main language gives both (US, GR, IR). A country or region with many languages gives a region only (IN, CA, CH, BE). The same applies to AF (Africa), EX (Former Yugoslavia), LAT (Latin America), AS (Asia) and SC (Nordic countries). Other codes show as they are, under Language (NF, AMZ, D+, TOP).

How the filter applies:

- A result must match one chosen value in each section that has a choice.
- Results without that data are left out. This always applies to categories. It applies to channels under a decade or a genre.
- "Not in your sources" titles count by year. They are left out under a genre, a language or a region.
- Each section counts what the other choices leave. A chosen value with zero results stays, so you can clear it.
- **Clear filters**, in the dialog, clears all choices and closes the dialog.
- While a filter is on, the icon has the accent colour, and "Only <choices>" shows beside it ("Only panel-a · 1990s · Drama · English · Greece"). The phone's type chips count what the filter leaves. The phone's menu stays open while you choose.
- The choices go with the search to another tab and stay until Search closes. A new query drops a decade, genre or source that its results do not have.
- The filter does not search again. It does not apply on the Guide tab. "N hidden" still counts every source.

TV focus with the filter:

- Down from the field goes to the chosen pill, or to the icon.
- Down from the pills goes to the results. Up from the top result goes to the chosen pill.
- Up from the pills goes to the field.
- Left from the first item goes to the rail.
- OK on a pill keeps focus there.
- The dialog opens on the first chosen row, else on the first choice, never on Clear filters. OK keeps focus on the row. Close or Back puts focus on the icon.

**People** is a type between **Catalogue** and **Guide** when there is a TMDB key. It does not show on a child profile or in a Live TV section. It searches TMDB when you stop typing and shows **People**, **Films** and **TV Shows**. A person shows a photo or a letter, the name and up to two known titles, and opens the actor page. A title on the profile's sources opens on its source. Other titles show as "Not in your sources" with the Not available mark and open their TMDB page. To add such a title to the Wishlist, hold OK, press Menu or long-press. On failure, the app says "Couldn't reach TMDB" with Retry.

**Teams** (fr *Équipes*, mg *Ekipa*) is a type after People. It shows while the **Sports** switch of the Admin settings is on, not on a child profile, and only where Search covers live channels. It searches the teams and leagues of ESPN.

- The best team comes first, with its logo, name, sport and league. On TV, OK opens its page, and an arrow shows this. On the phone, tap the card. The best team has **Follow** and, after you follow it, its bell. The best team is ESPN's first result after two rules:
  1. A team whose full, short or other name is the query, or starts with it ("chiefs" finds Kansas City Chiefs).
  2. A men's senior team comes before a women's, reserve or youth team ("Bayern Munich II", "Jong Ajax", "U19"), unless the query names one ("bayern women").
  For two college sports with one name ("Alabama Crimson Tide"), the header shows the sport.
- Then come the other **Teams** and the **Leagues**. A soccer team shows its league by its ESPN name, such as "German Bundesliga". This name also separates men's and women's teams. "euro" finds the UEFA European Championship first. A star marks what the profile follows.
- A team page shows the logo, the name (as its games name it), the sport, the league and **Follow** / **Unfollow**. On TV the bell is to the right of this button. On the phone it is to the left. Follows are per profile and synced. Unfollow also clears the team's bell and its reminders. Bells on single games of other teams stay. Then come **Last 30 Days** (fr *30 derniers jours*, mg *Lalao 30 andro farany*) and **Next Games** (up to 10), by day in the device's time zone. The page opens on the next game. The results are above it, oldest first. A result shows the score with the home team first ("Germany 2 – 0 Serbia"), the competition and the day. A result opens nothing. Results cover every competition and show as soon as a game ends. With no result, no heading shows. A game in progress shows its score and game time ("66'", "HT") in place of the start time, in every list and in its sheet.
- A league page shows the games of the next 7 days by day, then its teams.
- A game row shows both teams, home first, with both logos. The home logo is on top. On a team page, only the opponent's logo shows. The row also shows the competition, the time and the best channel on the profile. The channel shows its logo and name without tags, and "+N" when N other channels show the game. The row says how the app found the channel:
  - "In the guide": a guide programme names the game.
  - "Event channel": the channel name names both teams ("UK| PPV 3: Bayern v Ajax"). A date or time in the name must fit the kick-off: within 15 hours, or from 3 hours before to 1 hour after when the name gives a time zone. Replays ("(R)", "Replay", "Re-air", "Rediffusion", "Highlights") do not count. A name with one team, or with only the competition, does not count.
  - "On ESPN": a channel named after the US network that ESPN, the NHL or MLB give for the game. The name can be the network alone, with a number ("ESPN 2") or with a sport ("Sky Sports Football"). Other channels of the network, such as "HULU ORIGINALS 1", are not listed.
  - "Not found on your channels" when no channel has the game. Networks with no channel on the profile never show.
- The game sheet is an overlay on TV and a bottom sheet on the phone. It lists the profile's channels that show the game, the best first. Each name shows once, in a fixed order. A programme that has not started shows its start time. A channel opens its preview. Before the game starts, the app asks: **Watch now**, **Remind me** (when there is no reminder), **Add to calendar** or Cancel. Add to calendar needs a calendar app. The event lasts until the guide programme ends, else 3 hours.
- A Sports page on screen reads its games again when they are 15 minutes old, and every 2 minutes while a game is on. The games stay on screen during a read and after a failure. A game that started more than 3 hours ago and is not on is hidden. On the phone, pull down to read the games and channels again at once. A failure shows "Couldn't load games" with Retry. A Nerd also sees the raw error under it.

Catalogue and Guide tabs: when Search covers live channels and a source has channels, the tabs **Catalogue** and **Guide** show under the header. Search covers live channels in "ALL", and in Live TV on TV. Guide is the title search of [Search the guide](#search-the-guide-epg-browser). It has the freshness line, the index progress, the recent searches and the results of that screen, but not its header buttons or its category filter. The tabs share the text. Only the tab on screen searches, and a tab runs the text when you open it. Each tab has its own recent searches. A guide result opens its channel. Back goes to the Guide tab. On the phone, this tab is in the Live TV tab, with the search on its Guide tab. TV focus: Up from the field goes to the selected tab. Down from the tabs goes to the field. Up from the first recent search goes to the field.

Not in your sources: with a TMDB key, a search of everything, Films or TV Shows also asks TMDB, from 3 characters. TMDB gives no adult titles. Films and shows that no Xtream or Jellyfin source of the profile has show in their own section under the catalogue results. The section shows at most 20, each with a "Not available" icon. They open their TMDB page. See [Wishlist](#wishlist). The catalogue results never wait for TMDB.

- The section does not show on a child profile, without a key, when TMDB fails, or with one source chosen. When TMDB fails, a Nerd sees the raw error.
- On TV, it takes first focus only when the catalogue found nothing.
- A search of everything gets a last pill, **Not in your sources (n)**. All counts these titles too.
- The typed text goes to TMDB. See `PRIVACY.md`.

Search looks in every Xtream and Jellyfin source of the profile at once. It merges the results and ranks them together. A title on two sources gives two results. Each result has its source badge when Search looks in more than one source. A result opens, and acts, on its own source. A source that fails is left out. A Nerd sees a `[dev] <source>: <error>` line for it. The error shows only when all sources fail. A profile with no Xtream or Jellyfin source searches its M3U, SMB and local sources.

Xtream and Jellyfin sources are searched in the catalogue on the device, with no network call. Search gives up to 200 results for each type. A Nerd sees "N hidden" for matches in categories that the content filters hide. Local and Remote M3U sources match titles in the playlist. SMB sources match the file names of items already loaded.

## Sports

Sports needs the **Sports** switch of the Admin settings on (Settings → Sources & Guide). The switch is on by default and applies to this device only. When it is off, the app calls no sports service and shows no sports content. Sports never shows on a child profile. The app reads only the teams and leagues that the profile follows. Follows are per profile and synced. The teams, leagues and games come from ESPN, the NHL and MLB.

- The Sports section: on TV, **Sports** is on the rail after the sections (fr *Sports*, mg *Fanatanjahantena*). On the phone, a **Sports** tab shows last on the bar, only while the profile follows something. At the top, **Following** shows the logos. Each logo opens its page. Then **Next Games** shows all their games in the next 7 days, by day. Each game shows once, with its best channel. A game opens its sheet. **Find teams** opens Search on Teams. On TV it is an icon action in the header. On the phone it is Search in the tab header. When nothing is followed, the section says "Follow teams and leagues to see their next games and the channels that show them here." with **Find teams**. A failure shows "Couldn't load games" with Retry.
- When you open a game's sheet, the app looks for its channels again. It then updates the sheet and the row or card. When this look fails, the old channels stay. To read all games again on TV, press **Refresh**. It is in the header of the Sports section, after the Reminders bell, and on a team or league page, after Follow. On the phone, pull down.
- Pinned days (TV and phone): a day's heading stays at the top while its games scroll, until the next heading pushes it up. On team and league pages, the heading goes away when the rows after the games reach it.
- The **Upcoming Games** row on Home (TV and phone) shows the next 10 games in the next 48 hours. It is first in the Channels group. A card shows both logos and each team on its own line, home first. It also shows the day and time and the best channel, with "+N" for more. The card opens the game's sheet over Home. The row does not show when Sports is off, on a child's Home, or when nothing is followed or coming. It loads after the other rows. It updates at most every 15 minutes, or at once after a follow changes. At the next start, the last row shows at once, without the games that ended.

Reminders: a game that has not started has a bell. On TV the bell is an icon action to the right of the game's row. On the phone it is at the end of the game's card. In the game sheet it is in the header. **Remind me** sets a reminder. **Reminder set** (a filled bell) clears it. Settings → This Device → **Reminder Time** sets when reminders ring, for games and guide programmes: at the start, or 5, 10 (the default), 15, 30 or 60 minutes before. A change moves the existing reminders.

- On a followed team's page, **Remind me of every game** sets reminders for all its games, also new ones. **Reminders set for every game** clears them. A game's own bell mutes one game.
- The first bell asks for the notification permission (Android 13 and later). Reminders stay on the device where you set them.
- When a reminder rings on the phone, or on a TV with the app closed, a notification shows the game and its best channel. A tap tunes the channel. With the TV app open, a banner shows Watch, Dismiss and **Manage reminders**. The banner takes the keys of the remote at once on every screen, also in full screen. Watch has focus. Without a channel, Dismiss has focus. Left and Right move focus, OK acts and Back closes the banner. Only the volume keys reach the screen under it. The banner closes after 30 seconds. While a dialog is open, it waits.
- A moved game rings at its new time. A cancelled or postponed game does not ring.

The **Reminders** page (TV and phone) lists every reminder of the profile in use on this device. It opens from a bell in the header of the Sports section and of Search the Guide. On the phone the bell is in the top bar. It also opens from Manage reminders. The page shows "Reminders ring on this device only", **Reminder Time** and **Clear all**. On TV, Reminder Time is an icon action labelled with the time. On the phone it is a clock icon. Clear all asks first and names the profile. It also clears the "every game" setting of every team.

- **Upcoming** lists the game and programme reminders, the soonest first. Each shows both teams or the programme, and the competition or the channel. On TV, a Nerd also sees the channel's source. Each also shows the day and time ("Today", "Tomorrow") and "Rings at <time>". **Open**, or OK on TV, opens a game's sheet or a programme's channel. For a programme that has not started, it asks first. A game that is no longer in its team's schedule says "This game is no longer in its team's schedule". **Remove** clears the reminder at once, with no Undo. On TV this button is **Remove reminder**. For a team with "every game" on, Remove mutes that game.
- **Every Game Of** lists each team with "every game" on, with its crest, next game and number of coming games. **Stop** turns it off. On TV this button is **Stop every game**.
- With no reminder, the empty state shows.

Known limits:

- A guide programme that names only the competition ("Basket-ball : NBA") finds no game.
- A women's or youth game with the same club names can match.
- A team search for a league name can show a team first ("euro" finds Europa Travels Ltd). The league is under Leagues.

## New Episodes

When a source adds an episode or a season to a show that the profile follows, the app tells you. This works for Xtream sources only. A profile follows a show when the show is a favourite, or when the profile played it in the last 60 days.

- After each catalogue sync, the app gets the episode lists of the followed shows that changed. It gets a limited number at each sync, and the others wait. A show that the panel never marks as changed is checked about once a week. A failed check never makes the sync fail.
- A new episode is an episode that was not in the stored list. The first list of a show gives no alert. Episodes that a source numbers again or uploads again also give no alert. The app keeps a found episode for 30 days.
- An episode is new for a profile when the app found it after the profile followed the show, and the profile has not started or finished it. Watching another copy of the title also counts. When you watch or mark the episode, it is no longer new on all devices. The content filters and the kids' filter apply. Only the source of the followed copy counts.
- The **New Episodes** row is first in the TV Shows group on Home (TV and phone). It has one card for each show, newest first, at most 20. The second line says "S02E05", "3 new episodes" or "New season". On the phone the card has two lines and no rating. The card opens the show page on the season of the first new episode. Hold OK or press Menu (phone: long-press) for **Mark new episodes as watched**, with Undo, and the favourite toggle. A child's cards have no actions.
- An accent **New** badge shows on the show's card or row in Favourite Shows, the New Episodes row, the TV Shows lists and Search. On TV Home cards and phone posters it is on the art. On the show page, each new episode has a **New** mark.
- Once for each find, device and profile, Home shows a banner: "3 shows you follow have new episodes". On TV the banner takes focus, and OK goes to the row. On the phone, a tap scrolls to the row. A child's Home has no banner. The app sends no system notification.

## Wishlist

The **Wishlist** holds films and shows from TMDB that you want, whether or not a source has them. It holds films and whole shows only, not seasons, episodes or channels. A child profile does not have it.

The TMDB page opens from "Not in your sources" and from a Wishlist title that no source has. It looks like a film page, for films and shows. It shows the art, genres, year, rating, the length (for a film) and the plot. In place of Play it says "No source has this title yet.". It has **Add to Wishlist** or **Remove from Wishlist**, with a bookmark icon. On TV this button has focus when the page opens. It has the **trailer** button when TMDB has a YouTube trailer or teaser. The page has these tabs, each when TMDB has data:

- **Details**
- **Cast**, at most 20
- **More Like This**, from the profile's first Xtream or Jellyfin source. A title that another source has shows as that source's title.

TV focus moves as on a film page. There is no Play. When a source gets the title, the page changes to that copy's page, even while it is open.

Names on TMDB lists (TV and phone): More Like This, a film's collection, the TMDB chart rows and Charts lists, an actor's rows and the Wishlist show the original name when it is in Latin letters ("Le Fabuleux Destin d'Amélie Poulain"). Else they show TMDB's English name. The Wishlist shows its stored title in the app language. These cards drop the name tags of the source, such as the language code or 4K, and keep the year. The pages they open, favourites, Continue Watching, Search and the catalogue keep the name of the source.

The list is per profile, synced, and exported with the favourites.

- Home has a **Wishlist** row in the TV Shows group and in the Films group, on TV and on the phone. It is under the favourites and above the chart rows. It shows only titles that a source has, marked Available. Its title counts the new ones ("Wishlist · 2 new").
- **Films** and **TV Shows** have a **Wishlist** list beside Recent and Favourites while the list has titles. See [Virtual Categories](#virtual-categories).
- A title opens its first copy on a source, else its TMDB page. Opening a title clears "new".
- On TV, hold OK or press Menu to remove a title. Undo stays for 10 s. On the phone, use the long-press menu of the list row. Home cards have no menu.

Available: each device works this out from its own catalogue, so devices with different catalogues do not undo each other. A source counts when it is one of the profile's Xtream or Jellyfin sources, and the title is in a category (a Jellyfin library) that the profile sees. The match is by TMDB id. A title without a TMDB id matches by title and year among the titles without a TMDB id. Thus a remake with the same name never matches.

When titles become available, Home shows a banner: "2 titles on your Wishlist are now available". It shows once for each title, on all devices. On TV it takes first focus, and OK goes to the row. On the phone, a tap scrolls to the row.

On film and show pages, only a title that is already on the Wishlist shows a bookmark, **Remove from Wishlist**, next to Favourite and Watched. The button stays until you leave the page. **Add to Wishlist** puts the title back. When you finish the film, or the show's last episode, the page asks once: "Remove <title> from Your Wishlist?". Finishing includes playing to the end and marking, also with Mark show as watched. **Remove** removes the title. **Keep** keeps it. On TV, Keep has focus. Back or a tap outside also keeps it. The answer syncs, so the question shows once on all devices.

To add a title from Search, hold OK or press Menu (TV), or long-press (phone), on a "Not in your sources" row. Do this again to remove it. A filled bookmark marks a Wishlist title.

Release status: a title that no source has shows one of these labels:

- **Coming <date>**. A show says **Starts <date>**.
- **In cinemas**, with "Digital <date>" when the date is known.
- **Out on digital**, in the last 90 days.
- Else **Not in your sources**.

The dates are for the device's region, else the earliest date. They update at most each week and do not sync. Search shows "Coming <date>". The TMDB page and the Wishlist lists show the full label. The Wishlist order is: available titles, then titles not out yet (soonest first), then the others (newest added first).

A film's collection row and More like this also show up to five TMDB titles that the source of the page does not have. A title that another source has opens there. The others have a cloud mark and open their TMDB page.

With several sources, "Available" names the source, and the language when the name has one: "Available · panel-a · EN".

Favourites gone from their source: when an Xtream source no longer lists a favourite film, show or channel, the favourite shows **Gone from source** on its second line. The app skips a source with an empty catalogue. Favourites counts these items ("Favourites · 2 gone"). When the same TMDB id is on one of the profile's sources, opening the favourite offers **Move to the other copy**. Else a message says that the source no longer has it. The app never moves or deletes a favourite by itself.

## Search the Guide (EPG Browser)

Search the guide finds programmes by title. It opens from Home's book icon when the index is ready, or from Search in a TV Guide. From a TV Guide, the "In <category> only" switch keeps the results on the channels of that guide. The switch is on by default. For Recent and Favourites, it covers every source. Search the guide looks in the guide sources of every source of the profile that can have channels, Xtream and M3U. It matches each airing to a channel of its own source. A guide source that several sources share gives one airing for each of them. With more than one source, an airing shows its source badge, and Watch opens that source. Channels that the profile cannot open are left out.

- Search is by programme title only, on the channels of the profile's sources.
- Results show by date (Today, Tomorrow, Yesterday, else "Tuesday, 3 November 2026"), then by programme. They show every programme that has not ended, at most 500.
- Badges show ON AIR and SOON. **Watch** opens the channel. For a programme that airs later, the app asks first and shows the start, the channel and the source. It offers **Watch now**, **Remind me** (when there is no reminder) and, with a calendar app, **Add to calendar**. The reminder rings at the Reminder Time, as a game reminder does. It is for the profile in use, on this device only, and works with or without the Sports switch.
- The header shows how fresh the guides are. When all guide sources are off, it says "Guide off: turn it on in Guide Sources". When there are none, it says "No guide sources configured". With a live source, the header also has **TV Guide**, a refresh of the old guide sources, and **Guide Sources**. TV Guide opens the Recent grid of the first live source, and Back returns to the search.
- While a guide updates, search uses the previous guide. Then the index takes the new data, for the refreshed guide sources only. While video or the sound of any other app plays, indexing waits. It starts again one minute after playback stops. The guide card then says "Indexing waits until playback stops". Until the index is ready, the app searches those guide sources with a slower scan. An index update that stops continues at the next start.
- On a device with less than 2 GB of RAM, such as a Chromecast HD, the automatic refresh runs only when the device is idle. A refresh that you start runs at once.
- When the index cannot be used, search scans the titles only and marks the results as possibly incomplete. It searches again when the index is ready. If the scan is too slow, the app says "The guide is updating…" or "The search index is being rebuilt…" and tries again by itself.
- On the phone, the date headers stay at the top. A card shows up to 3 airings, and the others are behind "N more airings". On TV the programme cards are glass.
- A Nerd sees the count, the time and the search path ("12 programmes (30 airings) — 0.4s [FTS phrase]"). The tags stay in English.

## Guide Sources (EPG Management)

All guide sources are on one page. Each XMLTV URL shows once, as a card. The card says **Used for** ("Used for: A, B"), or "Not used by this profile". The cards follow the order of the Sources list, then the order added. **Sources Without a Guide Source** comes after the cards. Each source there has an **Add guide source** icon action that opens Add for that source.

Settings → Sources & Guide → Guide Sources and Search the guide open the page at the top. Edit Source → Guide Sources and the Guide button of a source open it on that source. On TV, focus goes to the first card of the source, else to its Add.

- **Add** is a header icon on TV and in the top bar on the phone. With two or more sources, it shows a **Use for** list of check boxes. The source that the page opened on, else the first source, is checked. At least one must be checked. When you add a URL that an existing guide source has, the checked sources join that guide source, and it keeps its settings. The app says "Already a guide source: added for <sources>". The URL compare ignores letter case, a final `/` and a default port.
- **Edit** has the same Use for list. A source's own guide shows "Used for: <source>" as text. The app refuses a URL that another guide source has: "Already a guide source: <name>".
- **Delete** removes the guide source for all its sources. The confirmation names them. To stop the guide source for one source, clear that source in Use for.
- **Refresh stale** and **Retry failed** cover all guide sources. On the phone they are top-bar icons with the count, and show only when needed. A waiting card shows "Waiting for <name> to finish…" (or "Waiting to refresh…") with a moving bar, then its progress, then "Indexing…". Indexing can take minutes on a slow device. The statistics show **Downloaded in**, **Imported in** and **Indexed in**. When you ask for a refresh that is already asked for, the app only says "Already refreshing".
- When storage is almost full (less free space than 5 % of the storage, at most 500 MB), no guide refresh starts. The page shows "Storage almost full (… free): guide refreshes do not start until you free up space on this device.". A refresh leaves a message on its cards: the storage is almost full, with the ways to free space. The automatic refresh waits. A catalogue sync also waits and shows this reason.
- The switch on the card turns the guide source on or off, for this device only. A guide source that is off keeps its data, but the app does not use, search or refresh it. Its card then has **Clear guide data**. After a confirmation, this deletes the data and frees the space. It shows "Clearing guide data: 50,000 of 302,400 programmes…", "Freeing space…" and "Guide data cleared". It continues when you leave the page. The next refresh then gets the whole guide. Delete frees space in the same way. For a source's own guide (`<host> (Bulk)`), the switch is Provides a Guide in Edit Source. When the server address of an Xtream source changes, its own guide moves to the new server, and the old guide data is deleted.
- The card actions are, in the same order on TV and phone: Refresh, Edit, Auto-refresh (clock icon), Clear guide data (when off) and Delete (red).
- The card shows:
  - the label and the time zone offset. A change of the offset moves the times at once.
  - the last sync ("Never" before the first) and the latest programme ("3 Nov 2026, 14:30")
  - the auto-refresh ("Refreshes daily", "Auto-refresh off")
  - a status dot: green for fresh, yellow for old, red for an error, grey for off
  - the download and import percentages, with the channel and programme counts.
  After a failed refresh, the card shows **Last failure**, **Failures since last success** and the reason in red, until a refresh succeeds. These details stay on this device.
- A guide that has not changed is not downloaded again. Its card says **"Unchanged"**. The app tries again after a cut-off download and after a failed refresh.
- The guide keeps every programme in the file. A refresh removes the programmes that the file no longer lists and the programmes that ended more than 8 days ago. Catch-up shows up to 7 past days. When a programme runs past the start of the next one on its channel, it ends where the next one starts. A programme that ends on another day names that day ("18:25 – Mon 15:00").
- Each guide source has its own auto-refresh interval: Off, 6 hours, 12 hours, daily (the default) or weekly. While the guide source is off, the interval says "Off: not used, not refreshed". To change it, use **Auto-refresh**. On TV it shows a picker in place of the list. On the phone it shows a dialog. An older interval (4, 8 or 48 hours) stays as an extra choice until you pick another. One background job refreshes all due guide sources of the profile's live sources. A guide source that several sources share downloads once. You cannot set a time of day.
- **Guide Data Maintenance** (Settings → Sources & Guide) has three actions: **Delete leftover downloads**, **Delete programmes over 2 days old** and **Clear all data**. Clear all data asks first and keeps the guide source URLs. On TV it is a page with the status and three buttons. On the phone, the row shows the status, and a tap opens the three actions. Clear all data is last, in the danger colour.

For the pipeline, the index and the search internals, see [EPG_GUIDE.md](../developer/EPG_GUIDE.md) and [EPG_INDEX_STORAGE.md](../developer/EPG_INDEX_STORAGE.md).

---

## Player

The player plays HLS, DASH, MPEG-TS, MP4, MKV, WebM and more, with AC3, EAC3, DTS and TrueHD audio. Jellyfin plays each item as it is, or converted when the device cannot decode it. See [DESIGN.md](../developer/DESIGN.md#jellyfin-playback).

### TV Controls (D-pad)

- OK opens the controls and never pauses. The controls are a row of icon buttons, and the focused button shows its name. They hide 5 s after the last key. See [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md#live-tv-preview--dock-back-stack).
  - Live: Channels, Guide, Start over or Go back 30 minutes, Favourite, Subtitles, Audio, Quality, Stats. Start over and Go back 30 minutes are for catch-up, when the channel has an archive. Audio always shows, for Night Audio.
  - Films and episodes: the progress bar is above the row. The row has Play/Pause (with focus), Chapters, Favourite, Subtitles, Audio, Quality, Next episode and Stats.
  - Catch-up: the film controls under "CATCH-UP · programme · channel · day time". Play/Pause is first, then Watch live, and there is no Favourite.
- In Live TV, Up and Down change the channel in the list of the channel panel, with or without the controls.
- In Live TV, with no controls, Left and Right open the channel panel over the video. In the panel, Left and Right change the tab (Recent ↔ Favourites), OK tunes and Back closes.
- In films and episodes, with no controls or on the progress bar, a press of Left or Right jumps 10 s. Hold the key to move a scrub cursor faster and faster, up to about 10 minutes each second. Then release the key or press OK to seek. Back cancels. Rewind and Fast-forward move the same cursor, 10 s for each press.
- Play/Pause pauses and resumes. Back hides the stats and the controls, else leaves the player. In full-screen Live TV, Back goes to the preview.
- The Skip chip shows at the top right, where the Up Next card shows, while a skip segment plays (see [Skip chip](#skip-chip)). It takes focus when it appears, and OK presses it. Left, Right, Up, Down and Back keep their jobs.
- The live banner shows LIVE · channel, Now with progress, and Next. It shows for 3 s after a channel change, and with the controls. Only a Nerd sees the resolution and the codec.

### Mobile Controls

- A tap shows or hides the controls for 5 s. The controls show the title and the resolution and codec. For films and episodes they have −1 min, play-pause, +5 min and a seek slider. They also have Chapters (only when the item has chapters), Audio, Subtitles, Quality, Favourite, Stats, Info and Next episode. Chapters opens a list with each chapter's title and start time. The chapter that plays now is marked, and a tap seeks to the chapter.
- The Skip chip shows at the top right, in the corner of the Up Next card. It hides while the controls show, as they have their own Next button (see [Skip chip](#skip-chip)).
- Double-tap the left or right 40 % of the screen to seek 10 s back or forward. Each more tap on that side within 0.7 s adds 10 s, also during buffering. A pill shows the seconds and the target time ("12:40 / 47:00"). The seek bar moves there at once.
- In Live TV, swipe up or down to change the channel. A message shows for 3 s. Swipe right from the left edge to open the channels of the category. Swipe left from the right edge to open the Recent channels. A pick tunes the channel and closes the list. The player ignores swipes from the outer 10 % of the screen, which are system gestures.
- The player turns the phone to landscape. The rest of the app is portrait. Picture-in-picture starts when you leave the app during playback.

### Shared

<a id="skip-chip"></a>Skip chip (films and episodes): a text chip at the top right, where the Up Next card shows, shown only while the position is inside a part that the source marks, and hidden the rest of the time. There is no automatic skip: you press it. It seeks to the end of the part, and the progress is saved as for any seek. The labels are **Skip Intro**, **Skip Recap**, **Skip Preview** and **Skip Credits**. In the credits with a next episode, the chip reads **Next Episode**, shows the episode code beside it, and shows the episode's title and synopsis in a panel under it, as the Up Next card does (on TV, while the chip has focus). A source with no such data (Xtream, and an item that has none) never shows the chip.
- In the credits, or in a preview in the last third of the item, when a next episode can play, the chip reads **Next Episode** and plays it, as the Next episode button does. With no next episode (a film, the last episode), it reads **Skip Credits**.
- While the "Up next" card shows, the chip does not (the card has Watch now).
- Pressing the chip counts as an answer for the "4 episodes in a row" rule above.

Programme info (Live TV): when there is guide data, the player shows the current programme with its time and progress, and the next programme.

Track selection: the audio, subtitle and quality lists mark the active row.

- A pick saves the audio or subtitle track for the item. A new episode with no choice takes the last choice of the series.
- This also works on Jellyfin. The app keeps the choice, not the Jellyfin server. The server keeps the position and the watched state. Live sync sends the choice to the other devices of the sync group.
- A title with no choice starts on its own default tracks. Subtitles Off does not carry over.
- Leaving the player does not save the tracks.
- On Jellyfin, the app asks the server for the stream with the saved subtitle. When no subtitle is saved, it asks for no subtitle (Off). Thus the server never picks a subtitle and burns it in by itself. When the server transcodes, the stream holds no subtitle track of its own. The Subtitles list then shows the film's own subtitle tracks from Jellyfin, and Off. A pick loads the stream again at the same position.

Profile languages (films and episodes): with no saved choice, the tracks follow the profile's Audio Language and Subtitle Language. See [Profiles](#profiles) → A profile's page. The order is: the choice for the item, the choice for the series, the profile's languages, then the stream's default. These picks are not saved, so a later change of the setting applies. Live TV and catch-up keep the tracks of the stream, with English audio first.

- Audio: the first track in the profile's language. Else the original language: TMDB's original language, else a "VO" track, else the default. With no audio language, English comes first. The app never picks commentary or audio description.
- A track's language is its code, else its label ("VFF", "TrueFrench", "Français", "ENG"). When there is only one audio track, the code of the title can give its language ("FR - …"). A title tagged "VOSTFR" or "ENG-SUB" has the original audio.
- Subtitles: Stream Default, Off, or a language. With **Only When the Audio Is in Another Language** on, the language shows only when the audio language is known and different. When this setting is off, the language always shows. "None" still shows a forced track in the language of the audio. A track for the deaf and hard of hearing (SDH) is used only when no other track has the language.
- A Jellyfin item that the server converts plays the audio that the server chooses.

**Night Audio** is a switch, first in the Audio dialog. It works on TV and phone, for all video and all sources. It makes loud sounds quieter and speech clearer. With 5.1 or more channels, it makes the centre channel louder. It fades in and out with no click and no new buffering. While it is on, the device decodes surround bitstreams (AC-3, E-AC-3, DTS, TrueHD). A change restarts such a stream at its position. Atmos and DTS:X objects are lost. On a device with passthrough, the switch says so. When Night Audio is on, a dot shows on the Audio button and a moon on the TV live banner. It is one setting for each device and does not sync. It stays on until you turn it off, and needs no PIN. Stats for Nerds shows the output (**PCM** or **passthrough AC3**) and the gain.

Resume: the app saves the position of films and episodes while they play and when you exit. A title resumes after its first 2 %. In the last 12 % or the last 90 s, whichever is longer, it counts as watched and no longer resumes. The Up next card appears at the same point, but at most 4 minutes before the end. The title then leaves Continue watching. Start over plays it again. The app does not save Live TV positions.

Slow connection: when playback stops to buffer and the connection is too slow, the player says "Connection too slow for this video (needs ~60 Mbps, getting ~20 Mbps)". When the stream gives no bitrate, the message has no numbers and shows on the second stop within 2 minutes. The message goes after a minute without a stop.

The wait: while the player loads or buffers, a picture shows in place of "Buffering…". It is an iris for a film, a film reel for an episode, and a ring round the logo (or name) of the channel for a channel and for catch-up. The picture fills or turns with the buffer. It goes amber when the connection is slower than the stream. The logo or name shows at the top left. When a stream waits again, its last frame stays, and the picture takes a colour from it. The Live TV preview on TV and the phone's dock show the ring too. Screen readers say "Buffering" and "Tuning <channel>".

Stream info banner (TV): at the start and after a channel change, the banner stays during the wait. It hides 3 s after the picture starts. Buffering during a stream does not open it.

Buffering details (Nerd): under the wait picture, a Nerd sees more lines. They do not show in picture-in-picture. They also show under the TV tuning ring in full screen.

- A bar of the video held against the video needed, and the wait time ("1.4 / 2.5 s · 6 s").
- The connection, the speed, what the stream needs and the server ("Ethernet · ↓ 1.2 Mbps · stream needs 4.8 Mbps · panel-a.example"). The need is amber when the connection is too slow.
- After a failed load, an amber line ("2 errors · HTTP 503 · 3.4 MB received").

Stalled connection: after a minute with no data, playback stops with "Connection lost: no data for a minute…" and Retry.

Live reconnects: when a live MPEG-TS connection drops or the server ends it, the app reconnects at the live point at once. The last frame stays on screen, and no error shows. A server that keeps dropping the stream ends in an error. The app also reconnects a live stream that stops moving.

Unsupported formats: video with no decoder on the device stops with "Video codec not supported on this device: <codec>". This applies, for example, to Dolby Vision profile 5 on most devices. It also applies to video beyond the decoder, such as 8K on a 4K device.

Shared logins (Xtream): a source can have extra logins (Edit Source → Logins).

- The stream plays on the first free login, the last used first, then on the main login. This takes about half a second.
- When the panel gives no status, because it does not answer or gives an error page, the app tries a login that the panel did not refuse in the last 6 minutes.
- A channel change keeps the login in use.
- When the panel refuses a login as busy, the stream moves at once to another free login, at the same position. The app skips the refused login for 6 minutes. With no free login, it tries a login that the panel gave no status for. With none left, the app tries again every 20 s for up to 6 minutes.
- The message says that all N logins are in use only when the panel said so. Else it says that the provider refused the stream. Providers can do this for a few minutes after the internet address changes, for example with a VPN or mobile data.
- When the provider refuses a stream with HTTP 403 or 405, the stream moves once to another login. The app tries each login only one time in a playback.
- When no other login is left to try and the stream has not played, playback stops at once with Retry and "The provider refused this stream on every login.". With one login, or when the panel offered no other login, the message is "The provider refused this stream. Your subscription may have expired.". A Nerd also sees the HTTP status.
- A stream that played and then was refused gets the usual retries.

Buffering adapts to Wi-Fi or mobile data, and to live or on-demand video, with no restart. See [DESIGN.md](../developer/DESIGN.md#buffer-strategy).

### Match Frame Rate (TV)

**Match Frame Rate** is in Settings → This Device. It is off by default. It is a setting for each device, not synced or exported. The full-screen player sets the refresh rate of the display to fit the video: 24 fps at 24 Hz, 23.976 fps at 23.976 Hz (else 24 Hz), 25 fps at 50 Hz. The resolution does not change.

- Over HDMI, the screen goes black for a few seconds at a change. A film pauses until the display is ready, at most 6 s. A paused film stays paused.
- Live TV never waits. It changes only between the 24, 50 and 60 Hz families, so channel changes in one family keep the mode. The app knows a live rate about 2 s after the start.
- Back from the player gives the display its system mode again. The Live TV preview never changes the mode. A TV with one rate does not change it either.
- On Android 12 and later, the system setting Match Content Frame Rate set to Never turns this feature off. "Seamless only" and "Always" allow it.

### Stats for Nerds

On TV, the Stats button is there for every profile. It hides the controls and opens a panel at the top right that does not take focus. When the panel is taller than the screen, Up and Down scroll it ("▲ ▼ to scroll"). Left, Right and a single OK do nothing, so nothing behind the panel moves. Double-OK or Back hides it. Media keys still work. On the phone, the Stats button opens the panel, and X closes it. The panel updates every second.

- NAME: the raw name, and the raw name of the series. With extra logins, the login in use ("Login 2 of 3"). **Subtitles**: the selected subtitle, Off, or N/A.
- VIDEO:
  - the codec
  - **Range**: "Dolby Vision P5", "Dolby Vision P8.1", "HDR10", "HLG", "SDR", or N/A when the stream does not say. It shows what the player decodes. HDR10+ shows as HDR10.
  - **Method**, for Jellyfin films: "Direct play", "Direct stream", or "Transcode" with the reasons of the server
  - the decoder (hardware or software), the resolution, the frame rate ("23.976 fps", or "25.00 fps (measured)") and the bitrate
  - on TV also **Display** ("3840×2160 · 59.94 Hz", with "(matched)" when Match Frame Rate set it) and **Modes** ("23.976, 24, 50, 59.94, 60 Hz").
- AUDIO: the codec, the decoder (none during passthrough), the sample rate, the channels and the bitrate.
- NETWORK:
  - the connection: Ethernet, Wi-Fi, Mobile data or VPN
  - **Receiving**: the last 10 s. It is low when the buffer is full.
  - **Link Speed**: the estimate of the player, updated after each transfer
  - **Keeping up**: "No" in red while the slow-connection rule applies, else "Yes" in green
  - the buffer ("41s (to 1:00)"), the rebuffers and the quality changes.
- PLAYBACK: the position and the length.
- PERFORMANCE: the dropped frames (green below 0.5 %, yellow below 2 %, else red) and the drop rate.
- APP: the memory (green below 60 %, yellow below 85 %, else red), the garbage collections and the skipped frames.
- STREAM: Live or VOD, the retries, the health (healthy, unstable or degraded), the uptime and the URL. An Admin sees the address with the login masked, such as `http://host/movie/•••/•••/742199.mp4`, in up to two lines. An Admin also sees a **Connected to** line with the address and port that the stream plays from after every redirect, marked IPv4 or IPv6. Everyone else sees the file name.
- DEVICE: the model and the API level.
- The footer: the build time, the git hash and the device type.

---

## Watch State

The app keeps the position and the watched status with no time limit. Items in Recent (This Device) sets only how many cards show. This applies to Xtream, SMB, Local and Remote M3U. Jellyfin keeps this state on its server.

- You can mark a title watched or unwatched on the film details, in an episode's menu, for a season or a show on the episodes screen, in row actions and in search results. On Jellyfin, the mark goes to the server. Marking never adds to Recent. Only "mark unwatched" clears watched. A short replay does not.
- Other copies (Xtream only): when you watch one copy of a title, in another language or quality, all copies with the same TMDB title show as watched. Episodes match by season and number. Unmarking works the same way.
- Copies on your other sources (Xtream only): a film or an episode that you watched on one of the profile's Xtream sources also shows as watched on the copies on the profile's other Xtream sources. A film matches by its TMDB id. An episode matches by the show's TMDB id, the season and the episode number. A show's progress bar, its "Mark show as watched" wording, Up next and the New Episodes row use the same rule. An episode with no season or episode number does not match, and a title with no TMDB id does not match. Only the watched check goes across, not the resume point. Mark watched writes only the copy where you press it, and the other copies read it. A title is one thing across its copies. Mark unwatched on any copy clears the watched check on every copy on the profile's Xtream sources, with the same match, and keeps their resume points. This applies to a film, an episode, a season or the show. A source that the profile does not have is not part of it, and neither is Jellyfin.

## Virtual Categories

The virtual categories come before the categories of the source. On TV they are tabs above the list, after a tab for the category that you picked last. When you open a section again from the rail or Home, it starts on Recent.

| Category | Shown | Contents |
|----------|-------|----------|
| Recent | Always | All that you watched, newest first. Titles in progress also show in Home's Continue watching. One card for each series, and one for each film title on a source. Removing the card removes all entries of that title. **Live:** a channel that you pick goes in after the watch delay, 10 s by default. A channel that you zap onto (Up/Down in full screen, a phone swipe) goes in after one minute. A channel opened full screen from the preview goes in at once. Only time with a picture counts. On Remote M3U, a channel that the playlist no longer has says **Gone from source**, and OK says "<name> is no longer in its source.". On TV, Live TV's Recent is newest first in the list and the panels. In the preview's panels, the playing channel is first. In full screen, Up/Down keep the order of the first zap. On the phone, the dock's Recent list and the player's channel sheet keep their order while open. **VOD:** a title goes in after 2 %. The number of cards is set by Items in Recent (default 25). |
| Favourites | Always | Starred items by name, with no limit. The name counts the favourites gone from their source ("Favourites · 2 gone"). With tags, a row of tags (TV) or chips (phone) shows **All** and each tag. See [Favourite tags](#favourite-tags). |
| Wishlist | Films and TV Shows, when the section has a Wishlist title | The [Wishlist](#wishlist) titles of the section, available first. Each is marked Available or Not available. The name counts the new ones. |
| Favourite Categories | When there are some | Favourite categories |
| Recent Categories | When there are some | Categories that you browsed, up to 20, each once |
| Trending, Popular, Top Rated (one list each) | Films and TV Shows, when TMDB Charts is on (Settings → Sources & Guide), there is a TMDB key and a chart has a title in the profile's sources. These come last, so they move no other tab. | One list for each TMDB chart of the section. A child profile gets the kids' charts. Each list has the first 100 titles of the chart, in TMDB's order. Home's rows keep 20. Every list also shows the titles that no source has, marked Not available. These open the TMDB page and have no menu. A tab shows even with no title that your sources have. The app reads the titles when you open the tab. Each row has its source badge and opens on its source. On TV, each tab has a trending icon, with its name on focus. On the phone, each list has a chip. |

Content filters apply. When the profile hides an item's category, the item is also left out of Recent, Favourites, Continue watching and Home. On a child profile, this includes adult categories. The item comes back when you remove the filter. For a child on Xtream or Jellyfin, see Child Profile.

### Favourite Tags

A profile can tag its favourite channels, films and shows. A tag is free text of up to 30 characters. A favourite can have any number of tags. One set of tags covers all the profile's sources. Case does not count: "news" is the same tag as "News". A tag exists while a favourite has it.

- To set tags, hold OK or press Menu (TV), or long-press (phone), on a favourite in a list or a Home row. Then choose **Tags**. Check the tags, or add a tag in **New Tag**. On the phone, press **Add**. On TV, OK opens the keyboard, and Done adds the tag. **Save** keeps the tags.
- To filter, use the Favourites list. It shows **All** and the tags of the section under the tabs (TV) or the chips (phone). You can choose one tag at a time. The filter resets when you leave. It goes back to All when its last favourite loses the tag.
- **Manage Tags** is at the end of the row. **Rename** changes a tag everywhere. A rename to an existing tag joins the two tags. **Delete** removes a tag after a question.
- A favourite keeps its tags after Undo, and when you add it again in the same session.
- Tags sync with the favourite and go into the export. Jellyfin favourites are kept on the server and have no Tags.

Across the profile's sources: each source keeps its own Recent (up to Items in Recent), favourites and Recent Categories. The lists and Continue watching show those of all the profile's Xtream sources together. The film and show lists also show the Recent and Favourites of its Jellyfin sources. The app reads these from the server, which keeps them. The same title on two sources shows twice. A row opens, plays, is marked and is removed on its own source, and Undo goes back there. Clear Recent clears the section on all the profile's sources. Changes, such as a play or a live sync, show at once. The own lists of an M3U, SMB or local source show only on its Browse entry.

Source badges show only on a Nerd profile with more than one source. The Stream Name menu is the exception: it shows them to every profile with more than one source, a child too.

- The short name of the source ends the first line of the rows in Recent, Favourites and search results, at the right edge.
- It ends the title line of Home cards, category lists, the category results of search, the phone's All categories list, the copies picker, the Source rows of the search filter ("64 results" then the badge), and the channel rows of the game sheet.
- The Stream Name menu, guide search and the TV Guide show it first.
- A category named by one tag ("en", "4k") shows that badge ("EN", "4K").
- Recent Categories and Favourite Categories rows have no letter tile.
- Rows of one category have no badge.
- Film and show details show a **Source** row, also for a Nerd only.

Short names: set a short name in Edit Source → Badge → **Short Name**. It has up to 5 characters. You cannot use a short name that another source shows. Without one, the app uses the shortest start of the name that no other source shares. This start has 3 letters or more, and at most 5. Examples:

- "streamhub" gives STR.
- "lions" and "lionstv" give LIONS and LIOTV.
- "streamhubb" and "streamhubp" give STRB and STRP.
- The same name twice gives STR and STR2.

The setting shows such a name as "STR (automatic)". An automatic name follows renames. The short name syncs with the source. Screen readers, the Source row and the Stream Name menu use the full name.

Removing on TV: hold OK or press Menu on a row or a Home card. The menu opens on its first safe action. **Remove from Favourites** and **Remove from Recent** come last, in the danger colour, above Cancel. The phone menu has the same order. When the menu has only removals, or for Remove from Wishlist, Cancel has focus. A removal has no confirmation. Focus moves to the next item, and "Removed X · Hold OK or press Menu to undo" shows under the list for 10 s. Recent and Favourites have an edit mode, with a pencil in the header. In edit mode, OK removes a row and Back ends the mode. Recent's edit mode adds **Clear Recent**. It clears this section on all the profile's sources, and asks once. Home's Continue Watching, Channels and favourite rows have the same menu. It adds Mark as watched on films and Mark show as watched / unwatched on favourite shows.

Key hints on TV: a line at the bottom right shows the keys that work on the screen. Each key is in a chip:

- Live TV browse: "[OK] Watch [◀] Categories [Hold OK] Options"
- Film and show lists: "[OK] Open [◀] Categories [Hold OK] Options"
- Live TV preview: "[OK] Play [OK again] Full screen [Hold OK] Options"
- Home, Episodes (episode in focus), Search results: "[OK] Open [Hold OK] Options"
- TV Guide: "[OK] Open [CH ▲▼] Page [Hold OK] Options"

Hold OK does not show where it does nothing, for example on a child profile or for Jellyfin episodes. The line takes no focus and covers no row. It hides while Undo or a message shows. It does not show in the player, in Settings or in dialogs.

Row actions on the phone:

- Swipe right for Add to Favourites or Remove from Favourites. On films, episodes and shows, the swipe also gives Mark as watched or Mark show as watched, or the unwatched form.
- Swipe left in Recent or Favourites to remove.
- A long-press opens the same actions, then Cancel. Search results use this menu. Add to Favourites is the main button. A removal is never the main button.
- A removal shows "Removed <title> · Undo" above the dock for 10 s, until the screen changes. This also applies to a removal from a Search result, from the long-press of a category chip, and from the star of the swipe.
- Other short messages show in the same place, not as a system toast. Examples are "Joined", a source to sign in, and a link that no app opens. On TV, these messages show in a small bar at the bottom centre.
- **Clear Recent**: with Recent open and not empty, a red bin icon ends the chip row. It asks once.
- Home cards: Continue watching and Channels have Add to (or Remove from) Favourites, then Remove from Recent. The favourite rows have Remove from Favourites. The Wishlist row has Remove from Wishlist. All have Undo. A child's Home has none of these.

---

## Profiles

Avatar (TV and phone): the avatar shows the profile's colour and the lower-case first letter of each word of the name, at most 4 ("Grown-up" gives "gu"). A one-word name shows its first 4 letters ("Admin" gives "admi"). 4 letters show as 2 above 2. The letters use the title font of the Look, as large as fits. The avatar is as round as the buttons of the Look. This also applies on TV's profile picker. An emoji counts as one letter.

Switching: on TV, "Who's Watching?" shows at launch when there is more than one profile. It also opens from the profile item on the rail. On the phone, the avatar in the header of each tab opens a menu with the profiles and Settings. A profile's page in Settings → Profiles has **Switch to this profile**. After a switch, TV opens Home, and the phone opens the last tab of that profile.

Profile PIN: any profile can have a 4-digit PIN. By default no profile has one, and nothing asks. Use the **PIN** row on the profile's page. Without a PIN, choose one and type it twice. On your own page, type the current PIN, then choose **Change PIN** or **Remove PIN** ("Remove the PIN?"). An admin on the page of another profile goes straight to these actions. This resets a forgotten PIN. The PIN syncs for each profile. Backups leave it out.

When the app asks for the PIN: once per session, when you first open an Admin section and the profile in use has a PIN. On TV it asks on Right or OK on the rail row, and Cancel stays on the rail. On the phone it asks before the section opens, and Cancel stays on Settings. An open Admin section closes when the session locks. Settings, Your Profile and About open with no PIN. Protected screens that you reach another way also ask. Watching never asks. Picking a profile asks only to leave a child profile (the child lock). The session locks after an hour in the background, and when the profile in use changes.

Entry: TV shows four dots over a 3×4 pad. You can use the D-pad, or the digit keys and the Delete key of the remote. The phone shows the number keyboard. Tap the dots to bring it back. Messages show under the dots: a wrong PIN, the tries left, or a wait.

PIN on the phone: on a TV that live sync links to a phone, a PIN check has **Use my phone** under the pad. This does not apply to a new PIN or to the child lock. The button hides the pad, asks you to open Fijerena on the phone, and moves focus to **Use the TV**. Each linked phone with the app open shows "<TV> asks / Enter <profile>'s PIN". A phone that you open while the TV waits shows it too. The phone checks the PIN with its own try count and sends only "unlocked". Nothing unlocks on the phone. When you press Cancel on the phone, the TV shows "Cancelled on the phone.". After 2 minutes, the TV shows "No answer from the phone.". A phone ignores a request that is more than 5 minutes off its clock. Use the TV, a digit key, Cancel or Back close the prompt on the phone. The app trusts all devices of the sync group. The PIN dialogs on the phone block screenshots, recording and the Recents thumbnail.

After 5 wrong PINs, each try waits. The wait starts at 30 s and doubles up to 15 min. If the only admin forgets its PIN, only another admin or clearing the app data helps. The PIN keeps children and guests out. It is not real security.

The child lock is off in this version. Thus no switch asks a PIN, and these items do not show: the Set a PIN row, the no-PIN warning, and the last-admin line of Remove PIN. When the child lock is on, leaving a child profile asks for an admin's PIN. With no admin PIN, turning Child on says "No PIN is set: this child can switch to any profile." with a **Set a PIN ›** row. When another device deletes the child profile in use, this device moves to another child profile. Else it stays and asks once who is watching. The deletion applies after the next switch.

**Child Profile** is a switch on **Add Profile**, under the colours. It is also in the **Admin** section of a profile's page. A child profile:

- Sees only kids' categories on Xtream sources and kids' libraries on Jellyfin sources. The **Parental Controls** lists below set these. The filter reads only the names of categories and titles, not age ratings. A source with no kids' category shows nothing.
- Never sees adult categories, or titles and channels whose names mark adult content. This applies in every list, Search, More like this, Recent, Favourites and Continue watching. It adds to the profile's own content filters. These filters stay as they are when you turn Child off.
- On Xtream and Jellyfin, sees in Recent, Favourites, Continue watching and Home only the titles that are known to be in its categories (Jellyfin: libraries). The other titles come back when their category is known. Exceptions still show.
- Is never an admin or a Nerd. Turning Child on turns both off. The only admin cannot be a child. When no grown-up is left, the oldest profile becomes a grown-up.
- Keeps only its Xtream and Jellyfin sources when you turn Child on, unless that leaves no source. The Sources pane then says "Content filters don't reach this source" under the other sources.
- Has no Settings, on TV and on the phone. An admin edits its name and PIN on its page.

Child is per profile and synced, and applies at once. You need no PIN to make a child profile.

PIN reminder: while a child profile exists and no admin has a PIN, Settings → Profiles shows **Set a PIN for Settings** above the profiles, with a lock icon. It sets the PIN of the profile in use. It says that without a PIN, anyone can change sources, content filters and profiles.

**Parental Controls** is an Admin section of Settings, after Profiles, on TV and phone. Five word lists set what all child profiles see. The lists are the same on all devices:

- **Kids' Categories**: a category shows when its name has one of the words. The list starts with kids, children, family, cartoons, Disney (not Disney+), Pixar, DreamWorks, Ghibli, Nickelodeon enfants, jeunesse, kinder, niños, infantil, bambini, crianças, dzieci, bajki, barn, børn, çocuk, copii, děti, crtani, fëmijë, παιδικά and أطفال.
- **Kids' Film Categories**: the same, for films only (Animation…). Anime and Manga stay hidden.
- **Adult Categories**: these never show. The list starts with xxx, adult…, porn…, erotic…, erotik…, nsfw, playboy, sex, sexy, 18+ and +18. "Sussex" and "Kids 4-8" still show.
- **Hidden Titles**: these never show, also in a kids' category. The list has adult labels (xxx, porn…, erotic…, erotik…, nsfw, playboy, "adult content", "adults only", "not suitable for children", "rated r", 18+, +18), adult brands (Brazzers, Dorcel), and adult animation and horror (South Park, Family Guy, Rick and Morty, Adult Swim). "Adults in the Room" and "Sex Education" still show.
- **Exceptions**: a film or series that also shows from a hidden category that is not adult (Pokémon, Doraemon, One Piece, Naruto, Boruto, Dragon Ball, Detective Conan, Sailor Moon, Yu-Gi-Oh). On the phone, its category shows with only those titles.

An entry matches whole words, in any case, without accents. A `*` at the end matches any ending (`barn*`). A `+` is part of a word. **Reset to the app's list** asks first. Each word shows "Matches 70" or "Matches nothing on your sources". When you remove a word, the app offers Undo. **Check a Source** lists the categories that a child sees and does not see on a source. **Content Filters of Each Profile ›** goes to the profiles. A child's page has **Parental Controls ›**. Neither link asks a PIN. Changes apply at once. When two devices change a list at the same time, the later change wins.

Kids' Home (TV): a child watches what a grown-up put on its Home, or what it finds with Search.

- Home: the header shows the avatar, the name and the clock. The rows are Continue watching, Favourite channels, New Episodes, Favourite shows and Favourite films, one size larger. New Episodes shows the shows that the child follows, with no banner. Cards have no actions: Hold OK and Menu do nothing. An empty Home says "Nothing to watch yet. Ask a grown-up to add something."
- Rail: the avatar (to switch profile), Home and Search. A Settings screen that the child reaches another way closes and goes to Home.
- Search: films and shows only ("Search films and shows"). There are no channels, categories, Guide tab or hidden count. Hold OK does nothing.
- Closed exits: pages have no category link and no favourite star. More Like This and a film's collection show only allowed titles in the child's sources, never a title that no source has. The Live TV preview shows only Favourites, with no menu and no Guide button. Up and Down go through them. The player has no favourite button.
- **Favourites ›** on the child's page, in the Admin section, lets an admin search the child's sources. It shows only what the child may see: films, shows, then channels, 20 for each section and source. Press OK to star or unstar a title. The row stays. The favourites sync to the child's devices. The row's value is the count. Continue watching shows all that the child played.

On the phone, a child's Home has only Continue watching and its favourite channels, films and shows. All else is as for other profiles, within kids' categories.

A profile's page: **Your Profile** (Settings, all profiles, no PIN) has the personal rows of the profile in use. On the phone these rows show on Settings itself. A grown-up that is not an admin finds **Add Profile** there. **Settings → Profiles → a profile** has all rows, with the Admin rows. On TV this page is "Edit Profile". Changes apply at once. The name applies when you leave, and the app ignores a blank name. Only the theme pickers of the phone ask for OK. The rows:

- Name, colour, **PIN**, **Nerd** and **Language**. Language is Same as This Device, English, Malagasy or Français. See [Profile rules](#profiles).
- **Look**:
  - **UI Theme**: Custom, Standard, then Aurora (Modern), Balanced, Clay (Calm), Console, Crimson (Bold), Forest (Groove), Indigo (Dial), Meadow (admin only), Meadow dusk, Rounded, Royal (Spotlight), Sharp and Slate. A packaged theme locks Theme, Look and Feel and Accent Colour (it uses its own accent). It does not lock Poster in the Background. Each option shows in its own font and colours. TV previews the option in focus in the pane. OK applies it, and Back cancels. The phone previews an option that you tap, and OK saves it.
  - **Theme** and **Look and Feel**.
  - **Accent Colour**: see [Themes, Look and Feel, Language](#themes-look-and-feel-language).
  - **Poster in the Background** (on by default). Off hides the blurred title picture behind Home and the lists, and the title art on TV Home. This uses less memory. Glass panels then show the plain glass colour.
- **Playback**:
  - **Play Next Episode Automatically**.
  - **Audio Language**, English by default. The player uses it when a title has no saved track choice. Else it uses the original language. See Player → Track selection.
  - **Subtitle Language**: Stream default, Off or a language. Under it is **Only When the Audio Is in Another Language**, on by default.
  - The language list: English, French and Malagasy, then Arabic, Chinese, Dutch, German, Greek, Hindi, Italian, Japanese, Korean, Polish, Portuguese, Romanian, Russian, Spanish, Swedish, Turkish and Ukrainian. A code set on a newer version also shows.
  - These settings sync to the profile's devices.
- **Admin**, in Settings → Profiles only: **Child Profile**, **Admin** (not on a child), **Sources ›** (with two or more sources), **Content Filters ›** and, for a child, **Parental Controls ›** and **Favourites ›**.
- **Switch to this profile** and **Delete profile**. You cannot delete the profile in use or the last profile.

**Content Filters ›** shows when there is an Xtream or Jellyfin source. It opens the filter editor for this profile and a source. With two or more sources, it asks which source. Save stores the filters at once. They apply when the profile is in use.

**Sources ›** turns each source on or off for this profile. A new source is on only for the profile in use. A source that arrives through live sync stays on the same profiles as on the device that it came from. A profile keeps at least one source. There is no source picker: everything covers the profile's sources.

Adding a profile: the app asks for a name and a colour. It copies the filters and sources of the profile in use. These items are per profile: favourites, history, search history, sources, content filters, themes, accent colour, the poster switch, PIN, Admin, next episode and languages. These items are shared: the sources themselves, guide sources and other settings. The profile in use is per device. A switch takes a fraction of a second.

Profile order: all profile lists are by name in the app's language, ignoring case and accents.

Roles: each profile can have up to two of three roles. Roles are per profile and synced.

- Child: kids' filters and the kids' Home.
- Admin: manages the household and the device, in the Admin sections, behind its PIN. An admin sets this role. While no profile is an admin, 7 taps on the version also set it.
- Nerd: sees statistics, source badges and raw errors. A Nerd gets no right to manage. The switch is after the PIN row. An admin sets it on a grown-up. A grown-up sets it on its own page. Admin and Nerd are separate. In Malagasy, Nerd is "Mahay".

Profile rules: a child has Child Profile on. A grown-up is any other profile. An admin is a grown-up with Admin on. The app enforces these rules:

- A child changes only its colour, themes, accent colour, poster switch and next episode. It never changes its name, its PIN, Child Profile, another profile or the device.
- Any grown-up can add a profile with no PIN. The grown-up sets the name, the colour and Child Profile, and can never make an admin. Nobody adds a profile from the profile picker.
- Only an admin changes another profile, Admin, or Child Profile on an existing profile. Only an admin changes a profile's sources, content filters or a child's favourites, or deletes a profile.
- Live sync and backup restores never give Admin or Nerd to a child. With no admin left, the oldest grown-up gets Admin.
- On the phone, only an admin sees the page of another profile.
- The shared setup is admin only: sources, guide sources, the TMDB key, Parental Controls and live sync. These screens close for anyone else. Guide search shows Guide Sources only to an admin.
- The device settings are admin only (This Device): Language, Text & Grid Size, Items in Recent, Add a Channel to Recent After, Show Clock, Clock Background, Match Frame Rate and Show Key Input. Any profile can change Reminder Time (on the Reminders page) and Night Audio (in the player). These are also per device. The device's Language and Text & Grid Size are not synced or exported. Each profile can also choose its own Language on its page: Same as This Device, English, Malagasy or Français. This choice syncs per profile and wins over the device's choice.

## Live Sync

Live Sync is in Settings → Sync & Backup → Live Sync, for an admin only. It keeps these items the same on all devices of a group: profiles, sources, the sources of each profile, guide sources, favourites, watch progress, content filters and some settings. It works through a sync server that you run. The server is a Cloudflare Worker or a Docker image, in `code/server/`.

- The device encrypts all data before it sends it. The server sees no content and nothing that names you. A sync group is a random id.
- The Fijerena project runs no sync server and never gets your sync data.
- Live Sync is off on a device until you set it up there.
- Each source is on or off per profile. Thus sources that you turned on on two devices before they sync all stay on. A source that you added before the device joins also stays on.
- Local sources (phone only) and their watch progress, favourites, category filters, and profile links stay on that device and are never synced, exported, or sent via Send to TV. SMB sources do sync across devices.
- Watch progress goes at most once a minute while playing, and at once on pause, stop or end. Other changes go within seconds.
- A closed app catches up when you open it. A closed app sends only one thing by itself: a short note that it is there. When the catalogue or the guide updates in the background, the device sends its group what is pending, with its app version, at most every 3 hours. It receives nothing at that time.
- The devices list shows **Active now** for each other device that someone used in the last 5 minutes. Else it shows **Last active**, when someone last used the app on it. It also shows **Last seen**, the last contact with the server, but only when that is later. A device with no use on record shows only Last seen. Such a device has an older build, or nobody opened it since the update.

The Live Sync page:

- To start a group, enter the server address. If the server asks, also enter a setup secret.
- To add a device, use **Add** (on TV, an icon in the header). A phone scans the invite QR code of a member. A TV shows a code for a phone of the group to scan. A code works once, for 10 minutes.
- To manage the group: the last sync, Sync now, Full resync, the devices with Rename and Remove, and Leave the sync group. Full resync gets all data again and keeps the data that is newer here. When you leave, the local data stays. When another device removes this device (with an updated sync server), it turns Live Sync off by itself right away while open or on its next sync, keeps its local data, records the removal in Logs and shows "This device was removed from the sync group." once on screen.
- Device names: a device joins with its model name ("SHIELD Android TV"). **Rename** sets its name for the whole group and in "Playback stopped from <device>". An empty name goes back to the model name.
- Device builds: each device row shows its build, for example "2026.12.13.01 · debug · Android 11". It shows **Older build** when the build is older than the newest. It shows "Build not reported yet" before the device reports. A device shows a new build only after someone opens it.

Device logs: with **Share Logs with My Sync Group** on, a device sends its group a masked summary of its Logs. This setting is per device and on by default. The summary holds crashes, ANRs, system stops and errors in 7 days, failed server calls in 24 h, the last safe mode, and the newest 20 entries in 14 days. The device sends it when it comes to the foreground, and only when it changed or is a day old. A crash goes out at the next launch. Nothing goes in the background. When the setting is off, the device sends an empty report. A device that nobody opens sends nothing.

- Only a Nerd can read them. The row of another device has a **Logs** action. Your own logs are in Settings → About → Logs.
- **Device Logs** shows "Sent <date, time>", the build and the counts ("2 crashes, 1 ANR in 7 days", "No problems in 7 days" or "Logs not reported yet"). It also shows "Failed server calls (24 h): 37" and "Started in safe mode <date>". Then it shows each entry: the time, the kind (Crash, ANR, Stopped by the system, Error), the source, the error and the root cause, "This build" or "Before the last update", and the screen. With no entry, it says "No problems reported".
- On TV, the entries are focusable cards that scroll. On the phone, **Copy** and **Share** in the top bar copy the masked text.

Progress: a pass longer than a second shows a bar on the Live Sync page with "Receiving changes…", "Receiving 1,500 of 4,200" (or "Receiving… 1,500 so far") and "Sending 200 of 640". Under the server, the page says "Connected: changes arrive at once", "Connecting…", or "Reconnecting in 0:45" with **Reconnect now**. While the app is open and not connected, a pass runs each minute.

After an update that adds a kind of data, such as followed teams, the device gets all data again once.

Now playing: **Share What's Playing with My Sync Group** is per device. It turns on when the device joins a group, and you can turn it off. With it on, the device lists of the other members show what plays:

- "Playing · Malcolm X · 42:10 / 2:00:15 · Kid · My IPTV"
- "Live · BBC World News — Newsday · Kid · My IPTV". The programme shows when the guide has it.
- "Paused · …".

The position moves each second. A device that sends nothing for 3 minutes shows as idle.

Remote Stop (phone only): **Stop** shows on the row of another device that plays or is paused. After a confirmation, it shows "Stopping…". After about 90 s with no answer, it shows "Couldn't reach <device>". The other device stops only the playback that it has on now. It saves the position, goes to Home and shows "Playback stopped from <device>".

Send to TV (phone): the **Send to TV** action sends a film, an episode or a channel to a TV of the group. It is on the film page, the show page, the episode menu, the long-press menus of lists and Home, and the top bar of the player. It cannot send a whole show, a category or catch-up. It shows when the group has a TV that supports it.

- The picker lists the TVs as **Open** (seen in the last 90 s), **Not open · Open Fijerena on the TV**, or **Needs an update** (an older version, or not reported). With one TV open, the phone sends at once.
- The TV shows "<device> sends <title>" with **Play** and **Dismiss**, for 60 s. It adds the position, and "for <profile>" when that profile is not in use. A newer request replaces the old one. The TV never plays without Play. The request waits behind dialogs and game reminders. On Safe mode, Newer data and Add Source, the TV answers busy. The TV checks the source, the profile and the filters first.
- Play saves what plays on the TV, switches to the sender's profile with no PIN, and plays from the phone's position. Back returns. When you send from the phone's player, the phone stops first. This frees a one-connection account.
- The phone shows "Sent to <TV>…", then one of: "Playing on <TV>", "<TV> dismissed it", "<TV> is busy", "<TV> doesn't have this source", "<profile> isn't on <TV>", "Not allowed on <TV> for <profile>". After 20 s with no answer, it shows "Couldn't reach <TV>". A TV ignores a request older than 2 minutes, by the server's clock. It never shows a request twice.

Move to another server: this button is above Leave, on any admin device. First update the app on every device of the group, and update the new server. The button is disabled, with a reason, in these cases:

- a device needs an update ("Update first: Living Room TV, Bedroom TV")
- another device moves the group
- the last old server is not purged or forgotten.

Enter the address and press **Check server**. The server must be updated, and it can ask for a secret. Then press **Move**. The steps show as "Checking the new server…", "Creating the group on the new server…", "Copying 1,200 of 4,000", "Switching to the new server…" and "Moved.". Keep the device on until the copy ends. When a move stops, the app says so. A Nerd also sees the raw error. **Move to another server** continues the move.

- **Cancel move** asks: "The move stops. This device keeps syncing with <old address>. The new server's copy is deleted if it answers.". It then shows "Cancelling the move…". After the move is written to the old server, the app says "Other devices may have moved already: the move must finish."
- Other devices switch when you open them. A device that joined during the move reads "This group moved to <address>. Add this device from a device of the group."
- Old Server: admin devices show the old address and "Not moved yet: Living Room TV". **Purge old server** deletes the group's data there. It needs a confirmation, and shows when all devices have moved. The row then goes away on all devices. When the old server cannot delete, the app shows a hint and **Forget old server**. The hint says to delete the Docker `data` folder or the Cloudflare Durable Object yourself. The same applies when the old server does not answer ("Couldn't reach the old server.").

Resilience: a change that cannot apply waits and tries again. The app ignores changes that someone altered. Reconnects wait longer each time. When the device cannot read its sync link, it resets to unlinked.

Guide sources: a guide that two sources use syncs once. A guide added on two devices becomes one guide. The addresses are compared without case, a trailing `/` or the default port. The own Xtream guide of each source stays its own. Each device turns a guide on or off for itself, and this does not sync. Off stops the refresh of the guide and hides it. Clear guide data frees its space. Update all devices: an older version sees a guide only for its first source.

A Jellyfin source's login syncs with the source, encrypted. Its session syncs only for a Quick Connect source, which has no password. The session is also encrypted.

Live Sync does not sync the profile in use, Text & Grid Size, or Jellyfin favourites and history.

---

## Settings

Settings has three parts: **Your Profile**, the five **Admin** sections (for an admin only) and **About**. A setting of the whole household or the whole device is an Admin setting, behind the PIN. A setting of one profile is not. A grown-up that is not an admin sees only Your Profile and About, and nothing asks a PIN. Your Profile then holds the grown-up's own page and Add Profile. About holds About Fijerena, Device Info and Logs. On the phone, the three parts are sections that start closed. Tap a header to open or close it. A Settings search result opens its section first.

A child profile has no Settings. The TV rail and the phone's profile menu have no Settings item, but both still switch profile. If a child reaches a Settings screen anyway, the screen closes and Home opens. This can happen with a restored back stack, or when the device switches to a child while Settings is open. Only an admin adds or edits a source. For anyone else, Home asks for a grown-up, and Add Source and Edit Source close at once. A Jellyfin source with no login says "Ask an admin to sign it in".

There is always an admin. The Admin sections show as soon as a profile becomes an admin, for example the first profile of a new install. While no profile is an admin, seven taps on the version make the profile in use an admin. See [Admin](#admin). An admin gives or removes Admin with the switch on each profile's page in Settings → Profiles. The switch of the only admin is locked, with a note. When no profile is an admin, the oldest profile gets Admin back, on every device of the sync group. This can happen after an upgrade, a deletion, a sync or a backup import.

The Admin sections are, in this order: Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup. On TV they are rail rows under an "Admin" heading. On the phone they are rows under the Admin header. The first section that you open asks the PIN of the profile in use, once per session for all five. See Profile PIN. The rows inside ask nothing more. Your Profile and About never ask. A section that is open when the session locks again closes. The row of each section says what is in it. For example, Profiles shows the profile names. Each row in a section says what it applies to: this device, this profile, this source or the sync group.

On TV, Settings has a rail (about 30 % of the width) and, beside it, the rows of the selected entry. The header shows the profile in use. The rail is Your Profile, the "Admin" heading over the five sections, then About. The heading takes no focus. Before the PIN, a section shows only "PIN needed. Press OK to enter it." Choice settings open a one-column picker in the pane, on the current value. For the focus rules, see [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md).

On the phone, Settings is one scrolling list:

1. Your Profile, with the personal rows of the profile in use. Each change applies at once. The name applies when you leave Settings. A grown-up that is not an admin also gets Add Profile here.
2. The Admin header, with the five section rows. A tap asks the PIN and opens the section's page. Parental Controls opens its own screen.
3. About.

Pickers open as dialogs.

Search: a search field is at the top of Settings. On TV it is the first item of the rail. On the phone it is the first row of the list.

- It looks in the title and the description of every Settings row, in the app language, ignoring case and accents. This includes the group names and the rows of Live Sync and About Fijerena. It needs every word. Title matches come first.
- Each result shows the setting and its page ("Night Audio · This Device"). With no match, it says "No setting matches".
- You find only the rows that you can see. A grown-up that is not an admin finds no Admin rows. Only a Nerd finds the User-Agent rows. Conditional rows show only when they apply: Guide Sources, Refresh Charts, Restore from Downloads, Only When the Audio Is in Another Language and Leave Sync Group.
- Opening a result goes to the row on its page. For an Admin page, the PIN comes first. Where the row has a picker or a dialog, the result opens it: Language, Items in Recent, Add a Channel to Recent After, Text & Grid Size, Clock Background, Reminder Time, DNS over HTTPS, the actions of Guide Data Maintenance, and the TMDB key. A row with its own screen opens that screen, for example Manage Sources, Live Sync or Logs. Check a Source opens Parental Controls with Check a Source open.

| Entry | Rows |
|-------|------|
| **Your Profile** | Everyone with Settings, no PIN. The personal rows of the profile in use: name, colour, PIN, Nerd, Language. **Look**: UI Theme, Theme, Look and Feel, Accent Colour, Poster in the Background. **Playback**: Play Next Episode Automatically, Audio Language, Subtitle Language (and Only When the Audio Is in Another Language under a language). Add Profile, for a grown-up that is not an admin. See [Profiles](#profiles) → A profile's page. |
| **Profiles** (Admin) | Profiles (which one this device uses) and Add Profile. Each profile opens its page. Each change on it applies at once, with no Save. The name applies when you leave, and a blank name is dropped. The page has name, colour, PIN, **Look**, **Playback** and **Admin**. Admin has Child Profile, the profile's Admin switch, its sources, its content filters for each Xtream or Jellyfin source, a kid's Favourites and Parental Controls. Then Switch to this profile and Delete. |
| **Parental Controls** (Admin) | The five word lists, Check a Source and Content Filters of Each Profile. See Parental Controls under [Profiles](#profiles). |
| **This Device** (Admin) | Language. Text & Grid Size (TV only): Auto, or 8K / 4K / HD / SD (40 / 60 / 80 / 100 %). Auto is the default. It gives 4K on a 4K screen, HD on 1080p and SD below, and shows as "Auto (4K)". Items in Recent: 5–100, default 25, the cards in each Recent row. Add a Channel to Recent After: 5 / 10 / 15 / 30 / 60 / 120 s, default 10. The phone also allows a custom value of 5–120 s. With this setting, a channel that you only zap past is not added. Reminder Time: at the start, or 5, 10 (default), 15, 30 or 60 minutes before. It is also on the Reminders page. Show Clock (on by default on TV, off on a phone): the time at the top right of every screen. Clock Background (TV only, default Light): a None, Light, Medium or Glass plate behind the clock on every screen and in the player. Night Audio (off): see Player → Shared. Match Frame Rate (TV only, off): see Player → Match Frame Rate (TV). Show Key Input (TV only, off): see Home → Show Key Input. **DNS over HTTPS** (off by default): Off, Cloudflare, Google, Quad9 or Custom. Custom opens a dialog for an https address with a server name. If the address is not valid, the field says so. The dialog keeps the address when you pick Custom again. When DNS over HTTPS is on, every call of the app gets the server's address from that service over HTTPS. This covers streams, Xtream, Jellyfin, TMDB, images, guides, sync, sports and the speed test. Thus the internet provider cannot read or change the answer. It does not help when the provider blocks the server's address. When the service fails, that lookup uses the device DNS, and Logs records it. These always use the device DNS: home network names (no dot, `.local`, `.lan`, `.home`, `.internal`, `home.arpa`, `fritz.box` …), Remote M3U downloads and the YouTube calls of the trailer. A change applies to the next connection. For a Nerd only, **Use Default User-Agent** (on by default): every call sends `Fijerena/<version> (Android)`, and the trailer sends its browser User-Agent. When it is off, every call, the trailer too, sends **Custom User-Agent**. Jellyfin still names the app in its login header. When you turn it off with no text, the text dialog opens. The text is printable ASCII, 300 characters at most. A blank text means the defaults. The text stays when the profile stops being a Nerd. DNS over HTTPS and the User-Agent are not synced or exported (privacy: PRIVACY.md). The section ends with the **Danger Zone**, see below. |
| **Sources & Guide** (Admin) | **Manage Sources** (TV: under the heading Sources). Its value is the sources of the profile in use. It opens Sources, where you add, edit, sync data now, copy to another source, delete, and set guide sources. Under each source's name: its kind and subscription ("Xtream IPTV · Expires … · Max connections …", Trial account, "Not used by this profile"). An expired source shows in the error colour. For Xtream, it also shows its catalogue size on the device ("3,006 channels · 3,008 films · 447 shows"). A kind with 0 is left out, and hidden channels count. **Guide Sources**: one card for each guide source, with the sources that use it and its auto-refresh. It is hidden when no source on the device has live channels. **Guide Data Maintenance**: see [Guide Sources](#guide-sources-epg-management). **Film and Show Details (TMDB)**: On / Off / Key refused. See the TMDB key below. **TMDB Charts** and **Refresh Charts**. **Sports**. **Shrink Database** comes last. When its last run removed something, a Nerd sees its figures. |
| **Sync & Backup** (Admin) | Live Sync shows Off, syncing, failed, or when it last synced, and opens Live Sync. Back Up to a File saves the sources with their user names but not their passwords, the favourites, the watch history and the settings. See [Export / Import](#export--import). Restore from a File. Restore from Downloads shows only while a backup waits there. |
| **About** | About Fijerena, Device Info and Logs. Everyone with Settings sees them, with no PIN. |

**Danger Zone**: this group is at the end of Admin → This Device, on TV and phone, under a heading in the danger colour. These rows change the whole device. Each row asks first, and Cancel changes nothing.

- **Restart App** closes the app and opens it again on its start screen. When something plays, the question says that playback stops. Before the restart, the app writes what it has not written yet: watch progress, favourites and settings.
- **Clear Image Cache** removes the posters and logos kept on this device. Each screen downloads them again. The app says "Image cache cleared". Device Info shows the size of the cache, without a button.
- **Clear Guide Data** is the same as Guide Data Maintenance → Clear all data. It removes the programmes and channels of every guide source and keeps the guide sources. The guide downloads again at its next refresh.
- **Clear Catalogue** removes the downloaded categories, channels, films and shows of every source. Each source downloads them again at its next sync. Favourites and watch history stay.
- **Leave Sync Group** shows only while the device is in a sync group. It is the same as Live Sync → Leave the sync group. The device stops syncing, and its data stays.
- **Reset Settings** puts the settings of this device back to their defaults, then restarts the app. These settings reset: Language, Text & Grid Size, Items in Recent, Add a Channel to Recent After, Reminder Time, Show Clock, Clock Background, Night Audio, Match Frame Rate, Show Key Input, DNS over HTTPS, the User-Agent, TMDB Charts, Sports, the content update time and the guide time correction. These stay: sources and their logins, profiles, PINs, history, favourites, the sync link, Share What's Playing and Share Logs. Every setting that the sync group shares also stays: the Look, track languages, Admin, Nerd, Parental Controls and the TMDB key. Thus the reset does not reach the other devices.
- **Reset App** deletes all that the app keeps on this device: sources and their logins, profiles, history, favourites, settings, the guide, caches and the app's keys. Then it starts the app as a new install. The question has **Back up first**. This saves a backup to a file, as Back Up to a File does, and then comes back to the question. Then the app asks the PIN of the profile in use. With no PIN, it asks a second time. A device in a sync group leaves the group first, so the other devices drop it. When the sync server cannot be reached, the app says so and asks whether to reset anyway. Cancel keeps the device as it is, still in the group.

TMDB key: on TV this is a page in the pane. On the phone it is a dialog. No build has a TMDB key, so TMDB is off until you enter your own free key. The key is a v3 API key or a v4 read access token, from themoviedb.org → Settings → API.

- The page says what TMDB adds. It has the key field (hidden), **Test**, **Save** and **Remove key**. Test says that TMDB accepted the key, refused it or could not be reached. On TV, Remove key asks for a confirmation and never has first focus.
- The key is for the whole app. The app keeps it encrypted and sends it to the other devices of a sync group in the encrypted envelope. Exports never contain it.
- Without a key, the app sends nothing to TMDB and loses only extras. These are missing plots, years and episode synopses, age ratings, the title logo, the TMDB backdrop, and the More like this, Similar and collection rows. The hero then uses the source's backdrop or the poster.
- When TMDB refuses a key, the app uses no key and shows no error on screen. The row says **Key refused** until you save another key.
- Plots and synopses come in French when the app language is French, else in English.

**TMDB Charts** is a setting of this device. It is on by default and is not synced or exported. It controls the chart rows on Home and a tab for each chart in Films and TV Shows. When it is off, neither shows, and the app reads no chart. While it is on, **Refresh Charts** reads the charts again at once instead of after a day. It says "Charts cleared. Home reads them again."

- A chart shows at most 20 titles that the profile's Xtream or Jellyfin sources have, in the chart's order.
- Trending is TMDB's week.
- Popular is TMDB's popularity among titles with enough votes. A show counts only when it first came out in the last five years and had an episode in the last year. Talk, news, soap and reality shows do not count.
- Top Rated is the best average among titles with many votes that have been out for a year at least.
- A child profile gets kids' charts with the same names: Trending and Popular only. It has no switch for titles that no source has. Kids' Popular has Animation or Family films rated up to PG-13 (US), and Kids or Family shows, with no news, reality, soap or talk shows. Kids' Trending has the week's Family films, and Kids or animated Family shows. Titles that the parental controls hide are left out. On TV the child's Home shows these charts, and the cards open the title's page only.
- In the background, at most every 6 hours while charts are on, the app also reads the first 100 titles of each chart, whether or not your sources have them. A film or show page, and a TMDB-only card, then show the best place of the title ("#42 in Popular Films"). This applies to any title in the top 100 of Trending, Top Rated or Popular.

**Device Info** is for everyone. It shows facts that the app reads from the device, with no network call except the speed test. Refresh reads them again. Its sections start closed. Tap a title, or press OK on TV, to open a section. On TV, an open Network section has Test Internet Speed under its title. On the phone, Share sends the facts as text. Nothing secret shows: no passwords, user names, server addresses, IP addresses or Wi-Fi names.

- App: the version, the build, debug or release, the install and update time, the sources of the profile in use by type, and the number of sources and profiles.
- Device: the model, the codename, the Android and API level, the security patch, the processor architectures, TV or phone, and the device type (for example NVIDIA Shield, Sony Bravia, or "Phone or tablet").
- Memory: the free RAM of the total, the low-memory state, the app's memory and its limit.
- Storage: the free space of the total, each database, the image cache, the caches and the app files. To clear the image cache, use Admin → This Device → Danger Zone → Clear Image Cache.
- Display: the current mode, the density, the supported modes and the HDR types.
- Video decoders: each AVC, HEVC, AV1, VP9 and Dolby Vision decoder. For each, hardware or software, the largest size and frame rate, and the HDR and Dolby Vision profiles.
- Audio output: the formats that pass through to the receiver (AC3, EAC3, EAC3-JOC, DTS, DTS-HD, TrueHD).
- Network: the connection type, whether the internet works, metered, VPN, Private DNS, DNS over HTTPS, the Wi-Fi link speed and band (Android 12+), and the estimated bandwidth. Private DNS shows off, automatic or strict, never the server. DNS over HTTPS shows off, the service or Custom, never the address.
  - **Test internet speed** is an icon on the connection row. It downloads from Cloudflare's speed test server for 10 seconds at most. It downloads 200 MB at most, or 50 MB on mobile data or another metered connection. On such a connection it first asks "This test downloads up to 50 MB and uses your mobile data. Start it?" with Cancel and Start test.
  - The result says, for example, "Download: 38.2 Mbps on Wi-Fi, enough for 4K". The connection is the one when the test started, as on the connection row. 4K needs 20 Mbps, and HD needs 8 Mbps. Below that, the result says SD only.
  - A Nerd also sees the slowest and the fastest second, the time to the first byte and the MB read. Stop or Back stops the test.
- Power and background: the battery optimisation exemption, the standby bucket, the background restriction, the power source, whether a battery is present, and charging as Doze sees it. A Shield on mains never counts as charging. Also deep and light Doze (light from Android 13), and battery saver.
- Sync: the last catalogue sync of each source (time, duration, result), the last guide refresh, and the state and next run of the background catalogue and guide jobs.

**About Fijerena** is the first row of Settings → About. It shows the version, with the commit and its date in UTC under it. While no profile is an admin, 7 taps on the version turn Admin on. It also shows the line that Fijerena provides and hosts no content, and the copyright and licence notice (GPL-3.0-or-later, no warranty, the source address). On TV each block is one focusable row.

- Links: Source Code, Privacy Policy (PRIVACY.md, in English), Report a Problem (GitHub Issues) and Release Notes (the GitHub page of the version that runs, with what changed in it). Each opens a dialog with a QR code and the address. On the phone the dialog also has Open in Browser.
- Get the App: "Get it on" badges for Obtainium and for GitHub. The Obtainium badges add the phone app or the TV app with the APK filter `fijerena-phone` or `fijerena-tv`. The GitHub badge opens the latest release page. On the phone, three badges show side by side: "Phone App", "TV App" and "Both Apps". Each opens its QR code dialog with Open in Browser. On TV the rows are "Phone App with Obtainium", "TV App with Obtainium" and "Latest Release". OK shows the QR code for a phone to scan.
- Legal: Terms of Use and Open-Source Licences. The Terms of Use (TERMS.md) say that you alone are responsible for the sources that you add. A line under Add Source also says this.
- Credits: TMDB's logo and attribution, and the sports data credit (ESPN, NHL, MLB).

**Open-Source Licences** lists every library, font and badge image in the app, with its version and licences. This includes FFmpeg in Jellyfin's decoder and the Public Suffix List. An entry shows its licence texts. On TV each paragraph is a card, so the D-pad scrolls. A licence with no text shows its address. The list works offline.

**Shrink Database** asks first, with Shrink and Cancel. Then it removes the catalogue data, cache files, login files and guide sources of deleted sources, and compacts the catalogue database. It never touches favourites or watch history. Its row shows the time, rows and bytes of the last run.

**Logs** is in Settings → About, for everyone with Settings, with no PIN. It shows the newest entries first:

- the crash log
- the last 500 server calls that failed, with the address and the error ("No answer from panel-b.example", "HTTP 403 from …")
- what the streams of the player did: errors with their causes, reconnects with the reason, and waits of 1 s or more. A wait shows how long, why, and whether playback came back.
- Android's record of why the app last closed: ANR, crash or low-memory kill.

A new crash entry names the screen on top ("… · guide refresh failed · screen: MovieDetails"). Clear also sets the start of the device report to the sync group. See Live Sync → Device logs. On the phone, Share sends the whole log as a text file, and a hold copies one entry.

- A search field filters as you type, on the title, the detail and the causes, ignoring case. On the phone it is under the top bar. On TV it is above the first entry. With no match, it says "No results found". Share still sends the whole log.
- An entry with a stack trace shows one line with the root cause (for example "SocketTimeoutException: timeout") and a chevron. A tap or OK opens the chain of exceptions, one line each, and closes it again. Copy and Share keep the full stack trace, also for failed server calls.
- Logins are masked (`***`) everywhere. This covers the Xtream user name and password in stream addresses, password and token parameters, and `user:password@` in addresses. See [RUN_GUIDE.md](../developer/RUN_GUIDE.md) → Crash Log and Logs.

### Edit Source (Per-Source Settings)

Edit Source shows the connection form first. The type shows read-only. On TV the form is the left column. Then come these sections, in the right column on TV:

| Section | Settings |
|---------|----------|
| Badge (editing only) | Short Name: what the source's badge shows, up to 5 characters. When it is empty, the app makes one from the name ("(automatic)"). The app refuses a short name that another source uses. |
| Logins (Xtream, editing only) | The main login and any extra logins on the same panel. Each shows its status: the expiry date, "Not active", or "Password needed" when this device has no password for it. The status is yellow with 15 days or fewer left. It is red with 7 days or fewer, or once expired. Days are whole days, in the device time zone. The status is normal when unlimited or unknown. Manage Sources shows red only once expired. **Add login** (an icon) checks that the login signs in and is on the same server. Else it says why: "on a different server", "didn't accept this username and password", or a user name already there. Make main swaps a login with the main one. Remove on the main login makes the next one main. You cannot remove the last login. Live sync sends the extra logins and their passwords to linked devices. Copy To copies them with the connection. Update every device first: an older version that saves the source drops them. For playback, see Player → Shared logins. |
| Guide (sources with live channels) | Xtream: **Provides a guide** sets whether the source's own guide is a guide source. It starts on. It turns off when the guide comes back empty and never had channels, until you set it. An empty download of a guide that had channels is an error of that guide ("came back empty"), and the old guide stays. Off disables that guide source and keeps its stats. **Guide Sources ›** shows the count and the last refresh, and opens the guide sources of this source. |
| Advanced (Xtream, editing only) | Stream output format for Live TV: Auto, m3u8 or ts. Auto is the default. It uses m3u8 on mobile data when the server offers it, else ts. When the server refuses a live m3u8 stream, the stream plays as ts, and Auto keeps ts for that server until the app restarts. Playlist type: m3u_plus or simple. These save at once. |
| Library Data | Item counts for each content type. Xtream: "Last sync: finished at … • took …" (or "Last sync: never") and what the sync changed ("No changes since last sync", or "N added • N updated • N removed"). After a failed sync, "Last failure: …" with the date, time and reason, and "Failures since last success: N", until a sync succeeds. **Sync data now**. |
| Danger Zone | "Danger Zone ›" opens its own page, so no stray tap or OK reaches its actions. On the phone the page is full screen. On TV it shows in place of the settings column. The actions are: clear all favourites, clear all progress, and clear the cached library (all, or one content type). Each asks for a confirmation. |

A failed catalogue download deletes nothing. The app tries again after a network or server failure, but not after a refused login. The message names the cause ("The server took too long").

A cut-off list: when the server cuts off the list of channels, films or shows, the sync keeps what it read. It then reads the list again one category at a time. When all categories are complete, the sync succeeds and removes what the source no longer has. When a category fails, nothing is deleted and the sync fails. A Nerd sees the list, the cut and the category. Logs has an entry for each case ("catalogue sync: get_vod_streams fetched by category", or "… cut off").

### Export / Import

Export and import are in Settings → Sync & Backup, through the system file picker. The app does not use Android's cloud backup. To move to a new device, use **Back Up to a File** on the old device and **Restore from a File** on the new one. You can also add the new device to your live sync group. The file holds the addresses and user names of your sources, so keep it private.

The file contains:

- Every source: name, URL, user name, type, configuration, settings with the content filters of the profile in use, and whether the profile uses it.
- Each guide source once, with its sources and auto-refresh. An Xtream source's own guide is not in the file, because its address contains the login. The source adds it again at its next login.
- The favourites, favourite categories and watch state of each source.
- The theme, Look and Feel, accent colour, and the Admin and Nerd switches of the profile in use. Admin and Nerd are imported only on a grown-up's profile.

Text & Grid Size and the language stay on the device. The app ignores the text size in an older file. A file with no Look and Feel or no accent colour leaves that setting as it is. When an older file has the guide auto-refresh off, its guide sources come in with auto-refresh Off.

The file does not contain passwords, caches or guide programme data. A guide source that you added by hand is exported as you typed it. Thus a password in its URL is in the file.

Import:

- "Select What to Import" offers General settings, Sources, Guide sources and Favourites. Favourites includes the favourite categories and the watch state. Only the checked parts come in.
- When a source name exists already, choose **Overwrite** to update it in place, **Duplicate** to add it with an `(imported)` suffix, or **Skip**.
- Guide sources merge by URL. An existing guide gets the sources from the file that it does not have yet. Sources that are not on the device are left out. An Xtream source's own guide is never merged.
- Favourites merge, and duplicates are skipped.
- A file that the app cannot read gives "Couldn't import the settings: <reason>" with a plain reason ("This file isn't a Fijerena settings file."). Only a Nerd sees the raw error.
- An added or overwritten source is on or off for the profile in use, as in the file.
- You must enter the passwords again.

---

## Themes, Look and Feel, Language

Each profile has its own colour theme and Look and Feel (its page → Look). Both pickers are in alphabetical order in the app's language. Each theme shows four dots of its colours. The row of each Look is drawn in that Look. Live sync takes the profile's look to every device. A new profile starts with the look of the profile in use. Both apps change their look when you pick a profile. "Who's Watching?" shows the look of the profile last in use.

Buttons are main, other or danger. On TV, buttons without focus look quiet, and a danger label shows in the danger colour. The focused button takes the focus fill. On the phone, the main action has the accent fill, and a danger button has the danger fill.

Themes are dark unless stated:

- Deep night (the default, electric blue), Midnight (navy into black, ice blue), Ember (warm charcoal, amber), Graphite (neutral greys, lime) and Amethyst (plum into black, violet). These five have a gradient ground.
- Aurora (neon green), Crimson (strong red), Forest (bright green), Royal (deep navy, royal blue), Clay (warm charcoal, terracotta), Pure black (near-white on black) and Slate (plain dark grey, light blue).
- Indigo (indigo with a soft glow, white accent, yellow badges and TV focus).
- Console (flat black, orange and lavender, pale cream TV focus).
- Meadow dusk (a painted night sky over dark hills, amber).
- **Daylight** and **Meadow** (a painted day sky over green hills, cream and moss) are light themes, for testing. Only an admin can pick them. A profile that has one keeps it.

Themes change without a restart. For the palettes, see [DESIGN.md](../developer/DESIGN.md#palettes).

**Accent Colour** is per profile and comes after Look and Feel. It is **Theme Default** or one of 8 colours: Blue, Red, Green, Orange, Gold, Cyan, Purple and Pink. Theme Default is the theme's own accent, and is the default. The colour replaces the theme's accent everywhere: main buttons, switches that are on, focus marks, the clock and the selected tab. Each colour has a bright tone for the dark themes and a deep tone for the light themes. Its text is black or white, so that it reads on the colour (at least 4.5:1). Each option shows a dot of its colour on the profile's theme. A check mark shows on the chosen one. While a profile uses a packaged UI theme, the accent is the theme's own and Accent Colour cannot be changed. TV previews the colour in focus in the pane. OK applies it, and Back cancels. On the phone, a tap applies it. The accent colour syncs, goes into the export, and is copied to a new profile with the rest of the look.

Look and Feel is independent of the theme. It sets the corners, the fonts, the focus zoom and outline, and the dialog position. The dialog position applies on the phone only. TV dialogs stay centred.

| Look | Fonts | Shape and focus |
|------|-------|-----------------|
| **Modern** (default) | Manrope titles over Inter | 12 dp corners |
| **Balanced** | IBM Plex Sans | |
| **Bold** | Inter, bold titles | 4 dp corners, white focus outline |
| **Calm** | Source Serif 4 titles over Inter | Soft 10 dp corners, a quiet focus with little zoom |
| **Cinema** | Source Serif 4 titles over Inter | 4 dp corners |
| **Console** | Antonio titles and labels in capitals over Inter | Pill buttons, no focus zoom or glow. On TV, a thin frame with bars down the left and across the top |
| **Dial** | Manrope over Inter | 12 dp cards, pill buttons and chips, spaced-capital chip labels, a focus lift with a shadow |
| **Grotesk** | Space Grotesk | Square corners |
| **Groove** | Manrope | Pill buttons and chips, bottom-sheet dialogs |
| **Meadow** | Klee One titles over Zen Maru Gothic | Round corners, a gentle lift |
| **Rounded** | Nunito | Pill buttons, bottom-sheet dialogs |
| **Sharp** | Barlow Condensed titles over Barlow | Square corners, full-screen dialogs, outline focus with no zoom |
| **Soft** | Lexend | 18 dp corners |
| **Spotlight** | Nunito, spaced-capital labels | 6 dp corners, a focus outline with a lift and a glow |
| **Standard** | The system font | |

The fonts ship under their open licences.

Language: the app is in English (the default), French and Malagasy. Each language is named in its own language. Text with no translation shows in English. The names of themes and Looks are translated.

Dates and times (TV and phone): day headers in lists say Today, Tomorrow, Yesterday, else the full date ("Tuesday, 3 November 2026"). Such lists are Search the guide, Sports and the TV Guide header. Compact places use the same words, else the short date ("Tue 3 Nov"). Compact places are the guide date tabs, game lines, programme details, catch-up and the watch question. Times follow the 12/24-hour setting of the device. Malagasy has its own day and month names.

## Admin

Admin is per profile, and off for a new profile. **To turn it on, tap the version on Settings → About → About Fijerena 7 times.** The last three taps count down. This works for the profile in use, only while no profile is an admin. See Profile PIN. An admin gives or removes Admin with the **Admin** switch on a profile's page in Settings → Profiles. An admin gets:

- the five Admin sections of Settings, behind its PIN. See [Settings](#settings).
- the "Updated …" time in the status line of the sources on Home
- Restore from Downloads, while a backup waits there.

## Nerd

Nerd is per profile, and off for a new profile. A child is never a Nerd. A Nerd sees the stats and extra information. An admin who is not a Nerd does not see them. Nerd gives no Admin right. A Nerd sees:

- source badges in lists, on Home cards, in pickers and in the source filter of Search, and the Source row on film, show and episode details
- the TMDB id row on film, show and episode details
- the raw error text under the plain message, with logins masked as in Logs. This applies to adding a source, Jellyfin and extra logins, the guide, guide sources, catalogue sync, live sync, imports, the player, TMDB and sports.
- the source type next to each source in Home's sources sheet
- the payload size and fetch time beside the item count of a category (TV)
- the stats line of the TV guide and the stats of the phone guide, and the programme and channel counts in Search the guide
- in Search: the stats line, the sources whose search failed, TMDB's raw error, and "N hidden" (matches that the category filters hide)
- in the player: on TV, the resolution and codec line. In both apps, what a wait is made of under the wait ring, and the raw error under a playback error.
- the figures of the last Shrink Database run, when it removed something
- Use Default User-Agent and Custom User-Agent in Admin → This Device, for an admin who is a Nerd.

## Resilience

- Error screens recover by themselves. An error that showed while the device was offline tries again once when the network comes back. Thus a TV that starts before its Wi-Fi is ready recovers without a key press. An error that showed while online does not try again by itself. The exception is an account in use elsewhere, below. Every error state looks the same in both apps: a title, a message, Retry, and Back where the screen has it. On TV, focus goes to Retry. The error of the player over the video is its own overlay. Raw error text shows only for a Nerd, masked.
- Provider's server down: a stream can fail with a gateway or Cloudflare status (HTTP 502–504, 520–527). 523 means that Cloudflare cannot reach the provider's server. During the first retries, for about 45 s, the player shows "Buffering…". Then it says "The provider's server isn't responding (HTTP 523). Trying again — playback starts by itself." with Retry and Back. When all attempts fail, it says "HTTP 523 — Server unavailable. Try again shortly."
- Account in use on another device: the provider can refuse a stream because all the connections of the account are in use (HTTP 456, 458, 460 or 511). The player says so within seconds. It tries again every 20 seconds for up to 6 minutes. Playback then starts by itself where it would have resumed. Some providers count a stopped stream for about 5 minutes when the next stream comes from a different internet address, for example mobile data or a VPN. Thus they refuse a change of device for that long. Devices on the same address take over at once. After 6 minutes, the player asks you to stop playback on the other device, then press Retry.
- Full disk during a write: when the storage fills during a catalogue sync, a guide download or a Remote M3U download, the error says "storage almost full", not "network error". Nothing tries again. The guide and the catalogue stay as they were.
- Storage almost full: every job that stops for space shows this message: "This device's storage is almost full. Free up space: remove apps that you do not use, or clear the image cache (Settings → This Device → Danger Zone) or the guide data (Settings → Sources & Guide → Guide Data Maintenance). Then try again. Automatic updates wait until then." Crash-loop safe mode also shows it while storage is low.
- The image cache uses 2 % of the device's storage, from 64 MB to 512 MB. On an 8 GB TV this is about 160 MB. To clear it, use Settings → This Device → Danger Zone.
- Not enough space for a job: before a large write, the app checks the free space. Large writes are a guide download or import, a rebuild of the guide search, a catalogue sync and a Remote M3U download. Without enough space, the job does not start or try again. The source shows "storage almost full". A Nerd also sees "Need 450 MB, 180 MB free". The guide or the catalogue stays as it was. When space is low, a guide refresh imports each source directly into the live guide, if there is space for that source.
- Connection slots (Xtream): a stream that nobody watches never keeps or opens one of the provider's connections. When the network comes back, only a stream that a screen still shows reconnects. A reconnect while paused waits for Play. Stopping or switching closes the request of the stream at once. On the phone, stopping removes the stream from the media session. Thus a headset, a car or the media controls cannot start it again with no screen. A film paused for 5 minutes stops its stream. It stays Paused on screen and opens again where it was when you press Play.
- Crash-loop safe mode: when the app closes soon after the start three times within 10 minutes, the next launch opens a safe-mode screen instead of Home. It skips the start-up work that could be the cause, such as the guide, catalogue sync and live sync.
  - **Continue** restarts normally.
  - **Clear caches** asks for a confirmation. It removes the guide index, the downloaded catalogues and the poster cache. It keeps sources, profiles, favourites and watch history.
  - **Show logs** opens Logs.
  - With Share Logs with My Sync Group on, **Send logs to my sync group** sends the report of this device once. It is an icon: on TV after Show logs, on the phone in the top bar. It says "Logs sent to your sync group." or "Couldn't send the logs."
  - See [RUN_GUIDE.md](../developer/RUN_GUIDE.md) → Crash-Loop Safe Mode.
- Data from a newer version: a newer version of Fijerena can save the sources of this device. This happens when you install an older build over a newer one, or restore a newer backup. The app then shows a screen that says so, instead of crashing at each start. **Close** leaves everything as it is, so that you can install the newer version. **Reset sources** asks for a confirmation. It keeps the sources database as a backup and restarts with no sources. Favourites and watch history stay.
