# Fijerena — Feature Reference

A native Android media player for Xtream IPTV, Jellyfin, SMB shares, local files and remote M3U playlists, on phones/tablets (`:mobile`) and Android TV (`:tv`: NVIDIA Shield, Chromecast with Google TV, Sony Bravia). This file describes what the user sees; architecture and file maps are in [DESIGN.md](../developer/DESIGN.md), screens and back-stack rules in [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md).

---

## Sources

| Source | Live TV | Films | TV Shows | Search | Progress sync | Auth |
|--------|---------|--------|----------|--------|---------------|------|
| **Xtream** | Yes | Yes | Yes | Local catalogue | No | Username/password |
| **Jellyfin** | No | Yes | Yes | Server-side | Yes | Username/password or Quick Connect |
| **SMB** (debug builds) | No | Yes | No | Filename | No | Optional |
| **Local** (debug builds) | With an M3U file | Yes | No | Filename | No | No |
| **Remote M3U** | Yes | Playlist entries that are video files | No | Title match | No | No |

Add Source offers SMB and Local for a new source only in debug builds (SMB cannot play yet; Local has no folder picker). You can still edit an existing SMB or Local source. You cannot change the type of a saved source.

Save checks the login first. On failure, "Connection Failed" gives the cause in plain words (login refused, nothing at this address, not an M3U playlist, server problem, no connection), never an HTTP code. **Go back** is the main action (focused on TV), **Save anyway** the secondary one. Guide errors use the same words.

Each text field shows the keyboard for its content: URL keyboard without autocorrect for addresses, email keyboard for user names, password keyboard for passwords and keys, capitalised words for names, phone pad for the guide's time offset.

Manage sources in Settings → Sources & Guide → Manage Sources (add, edit, guide sources, copy, delete). There is no "source in use": each profile has its sources (a profile's page → Sources ›), and Home, the sections, Search and the lists show all of them (see [Browsing across sources](#browsing-across-sources)). A new source is on for the profile in use.

**One Jellyfin login per source.** An admin signs in a Jellyfin source one time, in Add Source or Edit Source, for the full household; the login stays with the source. All profiles that have the source use that Jellyfin user, so they share its watch history, progress, watched marks and favourites on the server; Edit Source says so. Content filters still hide libraries for each profile. Live sync sends the login (encrypted) with the source, so other devices sign in by themselves. A Quick Connect source has no password, so another device cannot sign it in: an admin signs it in there in Edit Source, and until then it does not sync.

**Refused password.** A device that is still signed in does not use the password, so a wrong password can stay unseen until a device must sign in. When the Jellyfin server refuses the saved password (not a disabled account), a pop-up over any screen says "<Source> Refused the Password". For an Admin, **Enter Password** opens Edit Source (after the Admin PIN) with the password empty and focused; Save checks it, and live sync sends it to the other devices. Other profiles read "Ask an admin to enter the password again." **Not Now** hides the pop-up for that source until it signs in, its login changes or the app restarts. It does not show while Edit Source is open. Xtream gets no pop-up, because an Xtream server also refuses an expired account.

**Jellyfin Quick Connect:** in Add Source, choose **Use Quick Connect** instead of a password, then approve the 6-digit code in Jellyfin's web UI or another client. The app keeps no password, and the token stays on the device: live sync sends only the username to the other devices. Thus, use a password for a source that several devices share.

---

## Home

**TV.** Live TV, Films and TV Shows are on the navigation rail (Films and TV Shows merged across the profile's Xtream and Jellyfin sources; Live TV across its Xtream sources, only when one has channels). With only one section, the app opens it at launch. Home opens on the first Continue Watching card, else on the first channel; with no row at all, on the rail.

**Recent Channels** (TV): the last channel watched ("Last watched"), then Recent, each channel one time, at most 20. Then **Favourite Channels**. Both show "4m left • Now: <programme>" and a progress bar when the guide has the channel (see [Live TV](#live-tv)). OK opens the channel's preview; in full screen Up/Down zap through the card's own list, and Back returns to Home. Hold OK or Menu: the favourite toggle first, Remove from Recent or Remove from Favourites last (with Undo; see Removing on TV).

**Row order on Home (TV and phone):** Continue Watching, **Recent Channels**, then one group for each section on a faint tint of the section's colour, shown only when a row has a card:
- **Channels:** **Upcoming Games** ([Sports](#sports)), Favourite Channels.
- **TV Shows:** **New Episodes** ([New Episodes](#new-episodes)), Favourite Shows, the Wishlist's shows, Trending, Popular and Top Rated Shows.
- **Films:** the same for films.

Focus starts on a Wishlist or New Episodes banner, else on the first card. Home from the rail also opens on that first card. Back from a card's screen focuses that card again. A row scrolls only when the focused card is off screen, and then brings it in at the row's end. **Favourite Films** and **Favourite Shows** list the profile's favourites by name; OK opens the film's details or the show's episodes.

**TMDB chart rows** (Trending, Popular, Top Rated) show the chart's titles that the profile's sources have, at most 20, in chart order, each on its own source. They need a TMDB key and the **TMDB Charts** switch on (Settings → Sources & Guide); a child profile gets the kids' charts (see TMDB Charts). They load after the other rows and never slow Home; they take first focus only when Home has no other row. Hold OK or Menu gives the favourite toggle and Mark watched (a film) or Mark show as watched (a show), no removal. Phone: a long-press gives the favourite toggle only.

**Trending switch.** Each Trending row has an eye-icon switch after its title (struck out when off, filled in the accent when on). Its label (TV: on focus; phone: tooltip on long-press) gives the state: **Titles not in your sources: Off** or **On**. On, the row shows the chart's first 20 titles in TMDB's order; a title that no source has is a TMDB-only card marked Not available, which opens the title's TMDB page (with Add to Wishlist) and has no menu. The switch is per profile, synced, off by default, and the Charts list follows it. A Trending row shows even when the sources have none of its titles. TV: Up or Down into the row goes to its first title, never the switch; Left from the first title goes to the switch; Right or Down from the switch goes to the titles; Left from the switch goes to the rail.

Continue Watching, Channels and the favourite rows cover all the profile's Xtream sources; the film and show rows also cover its Jellyfin sources (their favourites come from the server). Each card acts on its own source and shows its source's name on a badge when the profile has more than one.

**Source status line.** Under the app name (TV) or the tab's name (phone), one line covers the sources that sync a catalogue (Xtream and Jellyfin):
- "Updating…", or "Updating 1 of 3…" with several; with a running count when known ("Loading channels… 1 200", then films, then shows; a Jellyfin show's episodes count with the shows).
- Else "Update failed" ("1 failed" with several).
- Else, for an admin only, "Updated <how long ago>" for the oldest update.
- Nothing when no source syncs (M3U, SMB or local folders only).

**Jellyfin catalogue sync.** A Jellyfin source copies its films, shows and every episode to the device: at once when you add it (with a password or Quick Connect), then on the same schedule as Xtream sources, and with **Sync Now** in Edit Source. Its film and show libraries are kept (a library of both kinds gives both); Live TV, collections, playlists, music, photos, books, home videos and music videos are left out. A later sync gets only what changed on the server since the last one, finds removed titles and titles moved to another library, and is a full one each week or after the server address or user changes. A server that lists nothing removes nothing. Your Sources shows the source's film and show counts. Watch history and favourites still come from the server. These titles are in the merged lists and Search (see [Browsing across sources](#browsing-across-sources)).

OK (TV; focusable only with text) or a tap opens **Your Sources**: each source's status and, after a failure, the cause (raw detail for a Nerd).

**Home while it loads:** on first show (app start, profile switch), shimmer rows show until the rows load; then all rows show together, so no row jumps. A return to Home shows the rows immediately. During an Xtream source's first catalogue sync (it starts when you save the source), a TV Home with no row says "Still loading your library…", and an empty phone list says it instead of "No films in this category".

**No rows.** A profile with no Xtream or Jellyfin source says "Pick a source to browse." with a **Browse <source>** button for each source (phone: on the tab root, with no bottom bar). With no source at all: "This profile has no source yet." with **Add Source**; a profile that is not an admin reads "… Ask a grown-up to add one." with no button.

**TV Home backdrop:** a blurred wash of the focused card's art; a film's or show's picture also shows sharp at the top right and crossfades between titles. With no card focused, it shows the last-played poster.

**Clock.** **Show Clock** (Settings → This Device; this device only, off by default, not synced or exported) shows the time (system 12/24 h) at the top right of each screen except full-screen playback, in the accent colour, with the date under it ("Tue 1 Dec", in the app language). On the phone it is under the status bar on each screen with a top bar. A soft halo keeps it readable on bright art. A screen reader reads the time and the date. Full screen, picture-in-picture and a full-screen phone dock show only the player controls' clock (time only, always on). It shows for all profiles, child profiles too.

**Show Key Input (TV).** For D-pad presses that seem to go missing. **Show Key Input** (Settings → This Device; this device only, off by default, not synced or exported) asks for how long: 5, 10 (default), 30 or 60 minutes. Each screen, full-screen playback too, then shows the last 10 keys at the top right, below the clock, on a panel of the theme's background at 50 %, each for 30 seconds: time to the millisecond, key name (KEYCODE_…), DOWN or UP, repeat count and, for a DOWN, "NOT handled" when the press did nothing. All keys show, also those in a dialog (after the dialog closes). The list takes no focus. A key that never reached the app does not show. The switch turns off at the end time, also after a restart.

**Phone Home and tabs.** A floating bottom bar (slightly transparent, corners from Look and Feel, the tab in use on an accent pill) has **Home**, a tab for each section the profile's sources have (Live TV only when a source has channels), and **Sports**. Under 380 dp wide it shows icons only, named in a tooltip on long-press. The bar shows in tabs and Settings, not in the player, Add / Edit Source or a profile's page.

Each tab's header has the **profile avatar** (gear badge; tooltip "Switch profile (<name>)"), the section's name, the status line, Search the guide (Home and Live TV, when the index is ready) and Search (all content on Home; on a section, that section, with an "All Content" chip). The avatar's menu switches profile, opens **Settings** (Back returns to the tab) and has a **Browse <source>** row for each M3U, SMB or local source.

**Home** (phone) has TV Home's rows at phone size, in the same order, each hidden when empty; no favourite-category rows. Recent Channels shows what is on now after the time left, with a bar under the logo. A card opens inside the Home tab as the lists open it, and the rows reload on each return.

Home's cards show the clean title, then the source's badge (Nerd) and the rating ("BEA ★ 7.8", none when 0), without tags. **Poster cards:** film and show cards in the favourite, Wishlist and chart rows are 2:3 posters (about three and a half on a phone screen) with two-line titles; an actor's rows, More Like This and a film's collection use them too. Continue Watching keeps 16:9 cards with a progress bar; channel rows keep logo cards. An empty Recent says "What you watch shows up here."; an empty Favourites tells you how to add one.

A list icon before a section's category chips opens **All Categories**, with a **Find a category** field (any part of the name).

Each section tab opens on Recent (newest first), with Live TV docked on the last channel. Each tab keeps its place when you switch; a tap on the tab you are on goes to its start. The app opens on the last tab used (per profile), Home on first launch. Back on a tab's start goes to Home; on Home it does nothing, so Back never closes the app. On TV, Back on Home and on the launch profile picker also does nothing.

**TV navigation rail:** faint icons on the left edge: your profile, Home, Search, Live TV, Films, TV Shows (those the sources have), Sports (while Admin's Sports switch is on; not for a child), **Browse <source>** for each M3U, SMB or local source, and Settings (not for a child). Left from the leftmost item opens it with names. A section opens where you left it; the section you are in goes to its start. Right returns. Back at a section's start opens the rail; Back again goes Home. Search on the rail searches the current section. No rail on the player or the Live TV preview. The first time, it opens by itself with "Press Left for sections". See [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md) → Back-Stack Rules.

### Browsing Across Sources

Films and TV Shows show the categories of all the profile's Xtream sources and the libraries of its Jellyfin sources in one list; Live TV shows those of its Xtream sources (Jellyfin has no Live TV in the app). Each list is in source order (the profile's order), under the merged virtual lists (Recent, Favourites, Favourite and Recent Categories). For a Nerd with more than one source, each category and each virtual-list row shows its source's name on a badge, and the TV header names the selected category's source.

Each source keeps its own hidden categories. A category, channel or title stays on its own source: stars, progress, watched checks, Now lines, TV Guide, Refresh, and Live TV's preview, dock, zap and Start over. The same item on two sources shows as two rows. Favourite Categories lists the starred categories of all sources.

A source that is not logged in yet shows its saved categories immediately. A source with nothing saved that does not answer in time is left out; the section shows an error only when no source loads (for a Nerd: each source's error). When you turn a source on or off (or add or delete one), every merged list, Home row, tab, Search and Manage Sources changes immediately.

**Long lists (TV).** CH+ / CH- and Page Up / Page Down move focus one screen up or down in channel, film, show and category lists and the Live TV panel.

**Expiry banner:** Live TV, Films and TV Shows (TV and phone) show a slim red strip under the header while an Xtream source of the profile expires in 7 days or fewer or has expired: "panel-d expires in 5 days", "… expires tomorrow", "… expires today", "… expired 2 days ago". Not focusable on TV; on the phone it hides with the chips while a preview is docked.

**Jellyfin sources** are in the merged Films, TV Shows, Search and Home rows, from the copy that the catalogue sync keeps on the device. A title on Jellyfin and on an Xtream source shows twice, each with its source badge. Recent and Favourites also show the Jellyfin server's lists; a server that does not answer adds nothing. A Jellyfin source has no **Browse <source>** entry.

**M3U, SMB and local sources** are not in the merged lists, Search or the merged history. Each gets a **Browse <source>** entry (TV: rail item; phone: avatar menu row) that opens that source's own section; with several sections, a dialog asks which.

**Continue Watching** (Films and TV Shows together) shows one card per show: the episode to resume; else the next unwatched episode ("Up next"; an episode watched in another language or quality counts as watched); else the first unwatched one; else the first episode, so a finished show stays. It works for shows watched on another device. Jellyfin titles are not in it yet. Films show only while mid-watch.

---

## Live TV

Channels by category from all the profile's Xtream sources (see [Browsing across sources](#browsing-across-sources)), plus the lists under [Virtual categories](#virtual-categories). A channel always plays beside the list on the same player as full screen, so full screen and back never restarts the stream.

- **TV:** Live TV opens the preview on the last channel watched (else the browse screen), or as you left it. In browse, OK opens the preview on a channel. In the preview, a move never changes the channel; OK on another row plays it, and a tuning ring with the logo shows until it plays. OK on the playing row goes full screen when it has a picture. Back while tuning leaves immediately. Below the video: name, category, Now / Next with progress, and the key hints "[OK] Play [OK again] Full screen [Hold OK] Options" (see Key hints on TV). The panel beside it has tabs for the category, Recent and Favourites (the list Up/Down zap through in full screen) and Refresh; Left/Right switch tabs from anywhere in the list. Back goes full screen → preview → browse → Home. When you leave the app, the preview pauses and stops after 30 s; on return the channel plays at the live edge, unless you paused it in full screen.
- **Mobile:** a tap docks the channel in a mini-player above the list; a tap on the dock goes full screen. The dock starts on the channel asked for (from Search or a guide) or the last one. Back goes full screen → dock → list → out. The screen turns with the device while a channel is docked. The **Playing** mark follows the channel that plays, also after a zap in full screen. While docked, tabs above the list switch between **Recent**, **Favourites** and the channel's category (the chips hide).
- **No picture (TV and phone):** when the load fails, or there is no picture 10 s after the pick (or later), the app says "<channel> is not available right now". TV: OK goes to the next channel. Phone: **Next channel** on the dock; a tap on the same row tries again.
- **Across sources:** each channel in Recent and Favourites plays from its own source. Up/Down in full screen (TV) step only through the playing channel's source and wrap in it; the phone's swipe zaps in the channel's category. The last channel watched is the newest across sources.
- **Time left on channel rows** (TV and phone): when the guide has the programme on air, a channel row shows "Now: <programme>" and a thin progress bar with the time left ("4m left", rounded up). This shows in Live TV lists, the TV channel panel and over the player, the phone's list, the TV preview and the phone dock. Home's cards show "4m left • Now: <programme>" with the bar under the logo. It updates each minute. Not in the phone player's channel sheets or search results.

Search, the TV Guide and Search the guide open Live TV on the selected channel; Back returns to them.

## Films

Films by category from all the profile's Xtream and Jellyfin sources (see [Browsing across sources](#browsing-across-sources)). On the phone, a film or show page opens on a full-width backdrop (TMDB's, else the poster) with the logo art (else the title) at its bottom; the clear top bar becomes solid when the backdrop scrolls away.

Details: plot, tagline, cast, director, genre, rating, year, duration, video/audio info. The Details tab adds country, original title, original language, spoken languages and studios (TMDB, else the source). Related titles, and the trailer (the source's, else TMDB's with a TMDB key).

The trailer plays full screen in YouTube's embedded player and closes at its end or on Back. On TV its title shows for five seconds and while paused. When the source's trailer fails, TMDB's plays. A removed video shows "This trailer is no longer on YouTube"; a video blocked from other apps opens in the YouTube app; a link that is not YouTube opens in the browser.

**Play**, or **Resume from …** with **Start over** when progress is saved (from 2 % until watched). Favourite and Watched toggles are beside it (no Watched for Jellyfin, which keeps that on its server); Watched hides the resume bar immediately.

**Stream Name** (Details tab) is a menu when other copies of the title (the same TMDB id) exist on the profile's Xtream or Jellyfin sources (with source badges). A copy on the same source replaces the one on screen; a copy on another source opens on that source, with that source's Play, progress and favourite. It shows the catalogue name of the copy on screen ("EN - Dune (2021)"). After a switch, TV focus stays on it (else on Play), and the menu stays usable while the new copy loads.

On an Xtream title, the plot and genres come from TMDB in French, else English, when TMDB has them; else from the source.

On a child profile, film, show and episode pages show no Video, Audio, Subtitles, Container, Stream Name, bitrate or TMDB id, and More Like This cards show no language tags.

## TV Shows

Shows by category from all the profile's Xtream and Jellyfin sources (see [Browsing across sources](#browsing-across-sources)). Season tabs are above the episode list; the page opens on the season to resume, else the first season with an unwatched episode. **Play** (and the "Continue Watching" badge) goes to the unfinished last-played episode, else the next unwatched one, else the first unwatched one, else the first episode. A mark as watched is not a play. Episodes show thumbnails, metadata and resume bars. The Details tab adds networks, creators, status and TMDB's season and episode counts, and **Stream Name** as on films.

- **Episode cast:** the episode's details (TV: episode panel; phone: episode page) have a **Cast** section: **Guest Stars**, then **Show Cast** (with a TMDB key), else the source's names as chips. Back from a person page returns to the episode.
- **New episodes:** a **New** badge on the show and a **New** mark on each new episode; see [New Episodes](#new-episodes).
- **Episode list (Xtream):** the device keeps the list until the series changes, you refresh it, or 30 days pass.
- **TMDB synopses:** with a TMDB key, episode synopses come from TMDB when the source has none. The player's info panel shows only the episode's own synopsis.
- **Next episode:** from 80 % of an episode, the player shows a Next episode button.
- **Play Next Episode Automatically** (per profile, Settings → Your Profile, off by default; Xtream and Jellyfin): near the end, an "Up next" card shows at the top right over the video: "Up next · S1:E2 · 0:45" with Watch now and Cancel, and under it the next episode's title and synopsis (3 lines TV, 2 phone; on TV only while the card has focus).
  - It shows when the time left is 12 % of the episode or 90 s, whichever is longer, but at most 4 min, and not early with an unknown duration. The countdown stops with the video.
  - **Watch now** plays the next episode; **Cancel** or Back hides the card for this episode.
  - With no answer, the next episode plays, at most 4 in a row: after 4 episodes with no key press or touch, the player goes back to the episode list.
  - Hidden in phone picture-in-picture (episodes continue). TV: the card takes focus on "Watch now"; Down from the player reaches it.
- **Mark watched** (not Jellyfin): in an episode's menu (TV: hold OK or Menu; phone: long-press): Mark as watched or Mark as unwatched, then Cancel. Both apps use a check in a ring for watched and an empty ring for unwatched.
- **Mark a season or the whole show** (not Jellyfin): a season through its tab's menu (TV) or a long-press on its chip (phone); the show through the action row's "Mark show as watched" ("… unwatched" when all are watched). This marks the current episodes only; later episodes show unwatched. Unwatched keeps resume positions; nothing goes into Recent. Play moves to the first unwatched episode. A show with one season has only the show action. A failure gives the cause in plain words.
- **From a show's row** (not Jellyfin): "Mark show as watched" (or "… unwatched") is in the row's menu in the TV Shows lists, Home's Favourite Shows and Search (TV: hold OK or Menu; phone: swipe right or long-press). If the episode list cannot load (offline), a message says so.

## Cast and People

**Cast tab.** With a TMDB key, the **Cast** tab of a film, show or TMDB page shows **Director(s)** (film), **Created By** (show) and **Writers** (at most 5), then the first 10 actors in billing order: photo (or a letter), name, "as <role>". A show's cast covers all seasons, in two rows, **Show Cast** and **Guest Stars** (one row when TMDB cannot split them). A "+N more" card adds up to 30 more actors for each press; on TV focus goes to the first actor added. TV: crew names are buttons and the cards a row; phone: chips and a grid. Without TMDB, the source's cast names show as chips.

**Person page.** Photo, name, birth and death, place of birth, a short biography (OK or tap for all), then **Films** and **TV Shows** rows of their titles that the profile's sources have, most popular first. Acting credits for actors; directing and writing credits for crew; no talk, news or reality shows and no "Self" roles; at most 50 credits, with the profile's filters. Each card gives the year and the part ("2014 • as Paul") or the job (Director, Writer, Creator). Each row has the Trending eye switch ("Titles not in your sources: Off" / "On"; not on a child profile), off each time the page opens; on, it adds titles no source has, marked Not available, which open their TMDB page. An empty row says "None in your sources".

**A person's shows.** A show card gives the episodes and role ("1 episode · as Merritt Rook"). OK or a tap lists the person's appearances (TV: overlay; phone: sheet): each named episode ("S9E17 · Authority") and each season with no named episode ("Season 3"), specials last. A line opens the show on that episode or season (it does not play). A line the source does not have shows "Not in your source" and opens the season with the note "S9E17 is not in your source".

People data refreshes at most weekly; Refresh Charts also clears it.

## Titles

Providers put tags into names ("EN - Breaking Bad", "DE| ZDF HD", "4K-NF - …"). The app shows the clean title with the tags in one small badge ("DE · 4K · Events"), without the code of the row's category (a "BG - …" category's films do not all say BG). Tags show on the second line of lists and search results, as pills on poster cards (quality, language, then "+N"), before the title in the player, at the top left of More like this posters, and not on TV Home cards. Stats for Nerds shows the raw names.

- **Code** before " - ", ":" or "|": "EN", "DE" (before ":" only two letters or a league such as NHL, NFL, NBA, MLB, ATP, WTA, SHL, UFC, so "TRON: Legacy" stays whole); on live channels the text before "|" ("UK-NOWTV", "HINDI"); two-part codes ("BLURAY-DE - ", "IN-TA - "); a repeated code shows one time.
- **Picture format** at the start or end ("4K - ", "[4K-DV-HDR] - ", "RTL HD", "(FHD HEVC)", "[UHD]", "ᵁᴴᴰ"): one badge per kind, the highest kept: 8K, 4K (UHD, 2160p), QHD, FHD (1080p), HD (720p), SD (480p); HEVC (H265); DV, HDR; 50 / 60 fps; LQ / HQ. RAW, 3D and IMAX stay in the title.
- **Audio and subtitles** in the provider's words ("(FRENCH ENG-SUB)", "VOSTFR", "[MULTI-AUDIO]", "(DUB)", "NAPISY", "sinhronizirano"); a live timeshift "+6H".
- **Year** in brackets: lists and search show it in the line under the title (year · length · rating); the player, posters, TV Home cards and undo messages keep it in the title. Spans ("(2018-2023)") and years without brackets stay in the title.
- **Events only:** "[LIVE-EVENT]", "(SOLO EVENTOS)", "… EVENTS ONLY" and similar give an "Events" badge.

An episode shows its own name ("Whatever You Do" from "Silo (2023) - S03E04 - Whatever You Do"), or nothing when the name only repeats the show and number.

---

## TV Guide

Live TV only, when the source has a guide (XMLTV or the source's own EPG). It opens from a category's TV Guide button, Search the guide (Recent) or the TV player's Guide button. Recent and Favourites guides merge all the profile's Xtream sources (with source badges on TV); each row stays on its own source. Category separators (`#### … ####`) are not channels. A source with no channels shows "No channels to show a guide for".

- The header gives the number of channels with listings, the guide's origin and its update time. With no listings it says "No listings" and why; after the last listing, "Listings end at …".
- A fixed channel column (logo, clean name, tag badges) is beside a time grid. A line marks now, past programmes are dimmed, the one on air is highlighted, and the grid opens at now (TV: 30 minutes from the left edge). A short programme shows its start time; an empty channel says "No listings". Listings load one page of channels at a time.
- **TV:** Previous day / Now / Next day, Search and Refresh. OK on a channel opens its preview; OK on a programme opens its details with **Start over** (when archived) and Watch channel. Archived past programmes show a replay mark. Long-press OK or Menu opens the channel's actions (favourite; Remove from Recent). Focus rules: [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md#tv-focus).
- **Mobile:** date tabs (Today, Tomorrow, Yesterday, else "Tue 3 Nov"; six days ahead and back to the longest archive, a week at most) with a Now chip. A tap on a channel docks it; a tap on a programme opens its details with Watch channel and Start over.
- **Catch-up (Xtream):** on channels with an archive (1–7 days), a past programme, or the one on air from its start, plays like a film: seek, pause, "CATCH-UP · programme · channel · day time", Watch live to go back; no Recent, no saved position. Start from the guide or the live player's **Start over**. With no programme on air, the player offers **Go back 30 minutes** ("Last 30 minutes") instead. Playback continues past the time you asked. A programme the panel cannot give says "This programme is not available to replay". On past days, the source's own guide fills the hours before the XMLTV guide starts. Channel rows show a catch-up badge ("↻ 7d").
- Search opens "Search the Guide" limited to the guide's channels.

## Search

Search covers Live TV, Films and TV Shows ("ALL", from Home) or one content type (from its category screen), from 2 characters. Results show by content type under headers that collapse, categories then items. A channel opens Live TV on that channel, a film its details, a show its episodes.

- **Type pills** (TV and phone): a search of everything with more than one kind of result shows **All content (n)**, each kind with its count, and **Not in your sources (n)**. A pill shows only that kind; All (or the same pill again on TV) shows all. The list starts at its top again. TV and phone share the choice.
- **Recent searches** show before you type, for each profile. The bin asks "Clear Recent Searches?" (Cancel has focus), then focus goes to the field (TV). Search the guide does the same.
- While the search runs, a spinner shows "Searching…". The prompt and "no results" use the empty-state layout.
- **Matching:** each word matches the start of a word in the name ("har pot" finds Harry Potter). On Xtream sources, a quoted word matches as a whole word, and quoted words match in order: `"la" land` finds La La Land but not TV LAND. A single quote inside a word is an apostrophe ("don't"). In Films or TV Shows, a number also finds the title with that TMDB id first (`9322`), then titles that contain it ("1917" still finds the film).

- **Filter:** a filter icon (phone: in the field; TV: at the end of the type pills, OK opens a dialog) narrows the Catalogue results. Each choice shows its count.
  - **Source** (one choice, **All sources (n)** then each source by name): Nerd profiles only, when the results come from two or more sources. With one source, the results lose their source badges and "Not in your sources" is hidden.
  - **Decade** (several, newest first): from the release date, else the year in the name ("Dune (2021)").
  - **Genre** (several, most results first): the source's genre text ("Drama, Crime"), split. The same genre in another language is a separate choice. Most providers give no genre for films in their lists, so a genre choice leaves those films out.
  - **Language** and **Region** (several each, most results first): from the code in front of the name ("EN - Dune", "GR| …", "SC-DO - …"). A language code gives a language in the app language (EN English, GER German). A country with one main language gives both (US, GR, IR). A country or region with many languages gives a region only (IN, CA, CH, BE; AF Africa, EX Former Yugoslavia, LAT Latin America, AS Asia, SC Nordic countries). Other codes show as they are under Language (NF, AMZ, D+, TOP).
  - A result must match one chosen value in each section that has a choice. Results without that data are left out (categories always; channels under a decade or genre). "Not in your sources" titles count by year and are left out under a genre, language or region. Each section counts what the other choices leave; a chosen value with zero results stays, so you can clear it.
  - **Clear filters** (in the dialog) clears all and closes it. While a filter is on, the icon has the accent colour and "Only <choices>" shows beside it ("Only panel-a · 1990s · Drama · English · Greece"); the phone's type chips count what it leaves. The phone's menu stays open while you choose. The choices go with the search to another tab and stay until Search closes; a new query drops a decade, genre or source that its results do not have. The filter does not search again. Not on the Guide tab. "N hidden" still counts every source.
  - TV focus: Down from the field goes to the chosen pill (or the icon), Down from the pills to the results, Up from the top result to the chosen pill, Up from the pills to the field, Left from the first item to the rail. OK on a pill keeps focus there. The dialog opens on the first chosen row, else the first choice (never Clear filters); OK keeps focus on the row; Close or Back puts focus on the icon.

- **People:** with a TMDB key, a type between **Catalogue** and **Guide**; not on a child profile or a Live TV section. It searches TMDB when you stop typing and shows **People** (photo or a letter, name, up to two known titles; opens the actor page), **Films** and **TV Shows**. A title on the profile's sources opens on its source; another title shows as "Not in your sources" with the Not available mark and opens its TMDB page (hold OK, Menu or long-press: Add to Wishlist). On failure: "Couldn't reach TMDB" with Retry.

- **Teams** (fr *Équipes*, mg *Ekipa*): a type after People while Admin's **Sports** switch is on, not on a child profile, and only where Search covers live channels. It searches ESPN's teams and leagues.
  - The **best team** comes first: logo, name, sport and league (TV: OK opens its page, an arrow shows this; phone: tap the card), **Follow** and, once followed, its bell. It is ESPN's first result after two rules: a team whose name (full, short or other) is the query or starts with it ("chiefs" finds Kansas City Chiefs), then a men's senior team before a women's, reserve or youth team ("Bayern Munich II", "Jong Ajax", "U19") unless the query names one ("bayern women"). For two college sports with one name ("Alabama Crimson Tide"), the header shows the sport.
  - Then the other **Teams** (a soccer league by its ESPN name, such as "German Bundesliga", which also separates men's and women's teams) and **Leagues** ("euro" finds the UEFA European Championship first). A star marks what the profile follows.
  - **Team page:** logo, name (as its games name it), sport, league and **Follow** / **Unfollow** (the bell is to its Right on TV, to its left on the phone). Follows are per profile and synced. Unfollow also clears the team's bell and its reminders; bells on single games of other teams stay. Then **Last 30 Days** (fr *30 derniers jours*, mg *Lalao 30 andro farany*) and **Next Games** (up to 10), by day in the device's time zone. The page opens on the next game; results are above it, oldest first, with the score ("Germany 2 – 0 Serbia", home first), competition and day. A result opens nothing. Results cover every competition and show as soon as a game ends. With no result, no heading shows. A game in progress shows its score and game time ("66'", "HT") in place of the start time, in every list and in its sheet.
  - **League page:** games of the next 7 days by day, then its teams.
  - **Game row:** both teams, home first, with both logos (home on top; on a team page only the opponent's), the competition, the time and the best channel on the profile: logo and name (without tags; "+N" when N other channels show it) with how it was found:
    - "In the guide": a guide programme names the game.
    - "Event channel": the channel name names both teams ("UK| PPV 3: Bayern v Ajax"). A date or time in the name must fit the kick-off (within 15 hours, or 3 hours before to 1 hour after when the name gives a time zone). Replays ("(R)", "Replay", "Re-air", "Rediffusion", "Highlights"), one team, or only the competition do not count.
    - "On ESPN": a channel named after the US network that ESPN, the NHL or MLB give for the game, alone, with a number ("ESPN 2") or with a sport ("Sky Sports Football"). Other channels of the network (such as "HULU ORIGINALS 1") are not listed.
    - "Not found on your channels" when no channel has it. Networks with no channel on the profile never show.
  - **Game sheet** (TV: an overlay; phone: a bottom sheet): the profile's channels that show the game, best first, each name once, in a fixed order. A programme not started shows its start time. A channel opens its preview. Before the game starts, the app asks: **Watch now**, **Remind me** (when there is no reminder), **Add to calendar** (with a calendar app: until the guide programme ends, else 3 hours) or Cancel.
  - **Updates:** a Sports page on screen reads its games again when they are 15 minutes old, and every 2 minutes while a game is on. The games stay during a read and after a failure. A game that started more than 3 hours ago and is not on is hidden. On the phone, pull down to read games and channels again at once. A failure shows "Couldn't load games" with Retry (raw error under it for a Nerd).

- **Catalogue and Guide tabs:** when Search covers live channels ("ALL", or Live TV on TV) and a source has channels, the tabs **Catalogue** and **Guide** show under the header. Guide is the title search of [Search the guide](#search-the-guide-epg-browser), with its freshness line, index progress, recent searches and results, but not its header buttons or category filter. The tabs share the text; only the tab on screen searches, and a tab runs the text when you open it. Each tab has its own recent searches. A guide result opens its channel; Back goes to the Guide tab (phone: in the Live TV tab, with the search on its Guide tab). TV focus: Up from the field to the selected tab, Down from the tabs to the field, Up from the first recent search to the field.

- **Not in your sources:** with a TMDB key, a search of everything, Films or TV Shows (3 characters or more) also asks TMDB (no adult titles). Films and shows that no Xtream or Jellyfin source of the profile has show in their own section under the catalogue results, at most 20, with a "Not available" icon; they open their TMDB page (see [Wishlist](#wishlist)). The catalogue results never wait for TMDB. Not shown on a child profile, without a key, when TMDB fails (raw error for a Nerd), or with one source chosen. TV: it takes first focus only when the catalogue found nothing. A search of everything gets a last pill, **Not in your sources (n)**; All counts these too. The typed text goes to TMDB (see `PRIVACY.md`).
- **Sources searched:** every Xtream and Jellyfin source of the profile at once, results merged and ranked together. A title on two sources gives two results, each with its source badge when more than one source is searched. A result opens, and acts, on its own source. A source that fails is left out (Nerd: a `[dev] <source>: <error>` line); the error shows only when all fail. A profile with no Xtream or Jellyfin source searches its M3U, SMB and local sources.
- **Xtream** and **Jellyfin** search the catalogue on the device, with no network call, up to 200 results for each type. A Nerd sees "N hidden" for matches in categories that the content filters hide. **Local / Remote M3U** match titles in the playlist. **SMB** matches file names of items already loaded.

## Sports

Sports needs Admin's **Sports** switch on (Settings → Sources & Guide; on by default, this device only). Off, the app calls no sports service and shows none of it. Never on a child profile. The app reads only the teams and leagues that the profile **follows** (per profile, synced).

- **Sports section.** TV: **Sports** on the rail after the sections (fr *Sports*, mg *Fanatanjahantena*). Phone: a **Sports** tab, last on the bar, only while the profile follows something. At the top, **Following** (the logos, each opens its page); then **Next Games**: all their games in the next 7 days, by day, each game once, with its best channel; a game opens its sheet. **Find teams** (TV: header icon action; phone: Search in the tab header) opens Search on Teams. Nothing followed: "Follow teams and leagues to see their next games and the channels that show them here." with **Find teams**. A failure: "Couldn't load games" with Retry.
- **Looking again for channels:** opening a game's sheet looks for its channels again and updates the sheet and the row or card; a failed look keeps the old channels. To read all games again: TV, **Refresh** in the header of the Sports section (after the Reminders bell) or a team or league page (after Follow); phone, pull down.
- **Pinned days** (TV and phone): a day's heading stays at the top while its games scroll, until the next heading pushes it up. On team and league pages it goes away when the rows after the games reach it.
- **Upcoming Games on Home** (TV and phone): the next 10 games in the next 48 hours, first in the Channels group. A card shows both logos, each team on its own line (home first), day and time, and the best channel ("+N" for more). It opens the game's sheet over Home. The row is absent when Sports is off, on a child's Home, or with nothing followed or coming. It loads after the other rows and updates at most every 15 minutes, or at once after a follow changes. The next start shows the last row at once, without ended games.
- **Reminders.** A game not started has a bell (TV: an icon action to the Right of its row; phone: at the end of its card; sheet: in its header). **Remind me** sets a reminder; **Reminder set** (filled bell) clears it. Settings → This Device → **Reminder Time**: at the start, or 5, 10 (default), 15, 30 or 60 minutes before, for games and guide programmes; a change moves existing reminders.
  - On a followed team's page, **Remind me of every game** sets reminders for all its games, also new ones; **Reminders set for every game** clears them. A game's own bell mutes one game.
  - The first bell asks for notification permission (Android 13 and later). Reminders stay on the device where you set them.
  - When one rings: on the phone, or with the TV app closed, a notification shows the game and its best channel (a tap tunes it). With the TV app open, a banner shows Watch, Dismiss and **Manage reminders**. It takes the remote's keys at once on every screen, also in full screen: Watch has focus (Dismiss without a channel), Left/Right move, OK acts, Back closes. Only volume reaches the screen under it. It closes after 30 seconds, and waits while a dialog is open.
  - A moved game rings at its new time; a cancelled or postponed game does not ring.
- **Reminders page** (TV and phone): every reminder of the profile in use on this device. It opens from a bell in the header (phone: top bar) of the Sports section and of Search the Guide, and from Manage reminders. It shows "Reminders ring on this device only", **Reminder Time** (TV: an icon action labelled with the time; phone: a clock icon) and **Clear all** (it asks first and names the profile; it also clears every team's "every game").
  - **Upcoming:** game and programme reminders, soonest first: both teams or the programme, the competition or the channel (with its source for a Nerd on TV), day and time ("Today", "Tomorrow") and "Rings at <time>". **Open** (or OK on TV) opens a game's sheet or a programme's channel (it asks first when the programme has not started); a game no longer in its team's schedule says "This game is no longer in its team's schedule". **Remove** (TV: **Remove reminder**) clears it at once, with no Undo; for a team with "every game" on, it mutes that game.
  - **Every Game Of:** each team with "every game" on, with crest, next game and number of coming games, and **Stop** (TV: **Stop every game**).
  - With no reminder, the empty state shows.
- **Known limits:** a guide programme that names only the competition ("Basket-ball : NBA") finds no game. A women's or youth game with the same club names can match. A team search for a league name can show a team first ("euro" finds Europa Travels Ltd); the league is under Leagues.

## New Episodes

When a source adds an episode or a season to a show that the profile follows, the app tells you. Xtream sources only. A profile **follows** a show that is a favourite or that it played in the last 60 days.

- **The check:** after each catalogue sync, the app gets the episode lists of followed shows that changed, a limited number at each sync; the others wait. A show that the panel never marks as changed is checked about once a week. A failed check never makes the sync fail.
- **What is new:** an episode that was not in the stored list. The first list of a show, and episodes that a source renumbers or uploads again, give no alert. A found episode is kept for 30 days.
- **New for a profile:** found after the profile followed the show, and not started or finished by the profile (also on another copy of the title). Watching or marking it clears it on all devices. The content filters and the kids' filter apply. Only the followed copy's source counts.
- **New Episodes row:** first in the TV Shows group on Home (TV and phone), one card for each show, newest first, at most 20. The second line says "S02E05", "3 new episodes" or "New season" (phone: two lines, no rating). It opens the show page on the season of the first new episode. Hold OK or Menu (long-press) gives **Mark new episodes as watched** (with Undo) and the favourite toggle. A child's cards have no actions.
- **New badge:** an accent **New** badge on the show's card or row in Favourite Shows, the New Episodes row, the TV Shows lists and Search (on TV Home cards and phone posters, on the art). On the show page, each new episode has a **New** mark.
- **Banner:** once for each find, device and profile, Home says "3 shows you follow have new episodes" (TV: a focus stop, OK goes to the row; phone: a tap scrolls to it). Not on a child's Home. No system notification.

## Wishlist

The **Wishlist** holds films and shows from TMDB that you want, whether or not a source has them. Films and whole shows only, no seasons, episodes or channels. Hidden on a child profile.

- **TMDB page:** opens from "Not in your sources" and from a Wishlist title that no source has. It looks like a film page, for films and shows: art, genres, year, rating, length (a film), plot, "No source has this title yet." in place of Play, **Add to Wishlist** / **Remove from Wishlist** (bookmark; focus on entry on TV), and the **trailer** button when TMDB has a YouTube trailer or teaser. Tabs, each when TMDB has data: **Details**, **Cast** (at most 20) and **More Like This** (from the profile's first Xtream or Jellyfin source; a title that another source has shows as that source's). TV focus moves as on a film page. There is no Play. When a source gets the title, even while the page is open, the page changes to that copy's page.
- **Names on TMDB lists** (TV and phone): More Like This, a film's collection, the TMDB chart rows and Charts lists, an actor's rows and the Wishlist show the original name when it is in Latin letters ("Le Fabuleux Destin d'Amélie Poulain"), else TMDB's English name (the Wishlist: its stored title in the app language). These cards drop the source's name tags (language code, 4K…) and keep the year. The pages they open, favourites, Continue Watching, Search and the catalogue keep the source's name.
- **The list:** per profile, synced, exported with favourites. Home has a **Wishlist** row in the TV Shows and the Films groups, under the favourites and above the chart rows (TV and phone), only with titles that a source has, marked Available; the title counts new ones ("Wishlist · 2 new"). **Films** and **TV Shows** have a **Wishlist** list beside Recent and Favourites while it has titles (see [Virtual Categories](#virtual-categories)). A title opens its first source copy, else its TMDB page; opening clears "new". TV: hold OK or Menu to remove (Undo for 10 s). Phone: the list row's long-press menu; Home cards have no menu.
- **Available:** each device works this out from its own catalogue, so devices with different catalogues do not undo each other. A source counts when it is one of the profile's Xtream or Jellyfin sources and the title is in a category (a Jellyfin library) the profile sees. The match is the TMDB id, else title and year among titles without a TMDB id (a remake with the same name never matches).
- **Banner:** when titles become available, Home shows "2 titles on your Wishlist are now available" once for each title on all devices (TV: first focus, OK goes to the row; phone: a tap scrolls to it).
- **On film and show pages:** only a title already on the Wishlist shows a bookmark, **Remove from Wishlist**, next to Favourite and Watched; it stays until you leave (**Add to Wishlist** puts it back). When you finish the film, or the show's last episode (played or marked, also by Mark show as watched), the page asks once "Remove <title> from Your Wishlist?". **Remove** removes it; **Keep** (TV focus; also Back or a tap outside) keeps it. The answer syncs, so it asks once on all devices.
- **Quick add from Search:** hold OK or Menu (TV), or long-press (phone), on a "Not in your sources" row to add or remove it. A filled bookmark marks a Wishlist title.
- **Release status:** a title that no source has shows **Coming <date>** (a show: **Starts <date>**), **In cinemas** (with "Digital <date>" when known), **Out on digital** (in the last 90 days), else **Not in your sources**. Dates are for the device's region (else the earliest), updated at most weekly, not synced. Search shows "Coming <date>"; the TMDB page and Wishlist lists show the full label. Order: available, then not out yet (soonest first), then the others (newest added first).
- **More like this:** a film's collection row and More like this also show up to five TMDB titles that the page's source does not have. One that another source has opens there; the others have a cloud mark and open their TMDB page.
- **Which copy:** with several sources, "Available" names the source and the language when the name has one: "Available · panel-a · EN".
- **Favourites gone from their source:** a favourite film, show or channel that its Xtream source no longer lists (a source with an empty catalogue is skipped) shows **Gone from source** on its second line, and Favourites counts them ("Favourites · 2 gone"). When the same TMDB id is on one of the profile's sources, opening it offers **Move to the other copy**; else a message says the source no longer has it. The app never moves or deletes a favourite by itself.

## Search the Guide (EPG Browser)

Search the guide finds programmes by title. It opens from Home's book icon (when the index is ready) or a TV Guide's Search; from a TV Guide, the "In <category> only" switch (on by default) keeps the results on that guide's channels (Recent and Favourites: on every source). It searches the guide sources of every source of the profile that can have channels (Xtream and M3U) and matches each airing to a channel of its own source. A guide source shared by several sources gives one airing for each of them; with more than one source, an airing shows its source badge and Watch opens that source. Channels that the profile cannot open are left out.

- Search is by programme title only, on channels of the profile's sources.
- Results show by date (Today, Tomorrow, Yesterday, else "Tuesday, 3 November 2026"), then by programme: every programme that has not ended, at most 500.
- ON AIR / SOON badges. **Watch** opens the channel. For a programme that airs later, the app asks first, with start, channel and source: **Watch now**, **Remind me** (when there is no reminder) and, with a calendar app, **Add to calendar**. The reminder rings at the Reminder Time, as a game reminder does, for the profile in use, on this device only, with or without the Sports switch.
- The header shows how fresh the guides are ("Guide off: turn it on in Guide Sources" when all are off, "No guide sources configured" when there are none). With a live source, it also has **TV Guide** (the Recent grid of the first such source; Back returns to the search), a refresh of the old guide sources, and **Guide Sources**.
- **While a guide updates**, search uses the previous guide. Then the index takes the new data for the refreshed guide sources only. While video or any other app's sound plays, indexing waits, and starts again one minute after playback stops; the guide card says "Indexing waits until playback stops". Until then, those guide sources are searched by a slower scan. An index update that stops continues at the next start.
- On a device with less than 2 GB of RAM (such as a Chromecast HD), the automatic refresh runs only when the device is idle. A refresh that you start runs at once.
- When the index cannot be used, search scans titles only and flags the results as possibly incomplete, then searches again when the index is ready. If that is too slow, it says "The guide is updating…" or "The search index is being rebuilt…" and tries again by itself.
- Phone: date headers stay at the top; a card shows up to 3 airings, the others behind "N more airings". TV: glass programme cards.
- A Nerd sees the count, time and search path ("12 programmes (30 airings) — 0.4s [FTS phrase]"; the tags stay in English).

## Guide Sources (EPG Management)

All guide sources are on one page, each XMLTV URL once, as a card with **Used for** ("Used for: A, B") or "Not used by this profile". Cards follow the Sources list order, then the order added. **Sources Without a Guide Source** follows, each with an **Add guide source** icon action that opens Add for that source.

Settings → Sources & Guide → Guide Sources and Search the guide open the page at the top. Edit Source → Guide Sources and a source's Guide button open it on that source (TV: focus on its first card, else its Add).

- **Add** (header icon on TV, top bar on the phone): with two or more sources, a **Use for** list of check boxes (the source the page opened on, else the first, is checked; at least one). When a guide source you added has the same URL (letter case, a final `/` and a default port do not count), the checked sources join it and it keeps its settings: "Already a guide source: added for <sources>".
- **Edit:** the same Use for list. A source's own guide shows "Used for: <source>" as text. A URL that another guide source has is refused: "Already a guide source: <name>".
- **Delete** removes the guide source for all its sources; the confirmation names them. To stop one source, clear it in Use for.
- **Refresh stale** and **Retry failed** cover all guide sources (phone: top-bar icons with the count, only when needed). A waiting card shows "Waiting for <name> to finish…" (or "Waiting to refresh…") with a moving bar, then its progress, then "Indexing…" (this can take minutes on a slow device). Statistics show **Downloaded in**, **Imported in** and **Indexed in**. A refresh that is already asked for only says "Already refreshing".
- **Storage almost full** (less than 5 % or 500 MB free): no guide refresh starts. The page shows "Storage almost full (… free): guide refreshes do not start until you free up space on this device.", a refresh leaves "This device's storage is almost full. Free up space, then try again." on its cards, and the automatic refresh waits. A catalogue sync also waits and shows this reason.
- **On and off:** the card's switch, for this device only. A guide source that is off keeps its data but is not used, searched or refreshed, and its card has **Clear guide data**: after a confirmation it deletes the data and frees the space ("Clearing guide data: 50,000 of 302,400 programmes…", "Freeing space…", "Guide data cleared"; it continues when you leave the page). Its next refresh then gets the whole guide. Delete frees space in the same way. For a source's own guide (`<host> (Bulk)`), the switch is Provides a guide in Edit Source. When an Xtream source's server address changes, its own guide moves to the new server and the old guide data is deleted.
- **Card actions** (same order on TV and phone): Refresh, Edit, Auto-refresh (clock icon), Clear guide data (when off), Delete (red).
- **Card details:** label and time zone offset (a change moves the times at once); last sync ("Never" before the first) and latest programme ("3 Nov 2026, 14:30"); the auto-refresh ("Refreshes daily", "Auto-refresh off"); a status dot (green fresh, yellow old, red error, grey off); download and import % with channel and programme counts. After a failed refresh: **Last Failure**, **Failures Since Last Success** and the reason in red, until a success. These stay on this device.
- A guide that has not changed is not downloaded again and reads **"Unchanged"**. A cut-off download and a failed refresh are tried again.
- **What the guide keeps:** every programme in the file. A refresh removes programmes that the file no longer lists and programmes that ended more than 8 days ago (catch-up shows up to 7 past days). A programme that runs past the next one on its channel ends where the next starts. A programme that ends on another day names that day ("18:25 – Mon 15:00").
- **Guide auto-refresh:** each guide source has its own interval: Off, 6 hours, 12 hours, daily (default) or weekly ("Off: not used, not refreshed" while off). Change it with **Auto-refresh** (TV: a picker in place of the list; phone: a dialog). An older interval (4, 8 or 48 hours) stays as an extra choice until you pick another. One background job refreshes all due guide sources of the profile's live sources; a shared guide source downloads once. There is no time of day.
- **Guide Data Maintenance** (Settings → Sources & Guide): **Delete leftover downloads**, **Delete programmes over 2 days old**, **Clear all data** (asks first; keeps the guide source URLs). TV: a page with the status and three buttons. Phone: the row shows the status; a tap opens the three actions, Clear all data last in the danger colour.

Pipeline, index and search internals: [EPG_GUIDE.md](../developer/EPG_GUIDE.md), [EPG_INDEX_STORAGE.md](../developer/EPG_INDEX_STORAGE.md).

---

## Player

The player plays HLS, DASH, MPEG-TS, MP4, MKV, WebM and more, with AC3, EAC3, DTS and TrueHD audio. Jellyfin plays each item as it is or converted when the device cannot decode it ([DESIGN.md](../developer/DESIGN.md#jellyfin-playback)).

### TV Controls (D-pad)

- **OK** opens the controls (never pauses): a row of icon buttons; the focused one shows its name. They hide 5 s after the last key ([NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md#live-tv-preview--dock-back-stack)).
  - Live: Channels, Guide, Start over or Go back 30 minutes (catch-up, when the channel has an archive), Favourite, Subtitles, Audio (always, for Night Audio), Quality, Stats.
  - Films and episodes: the progress bar above the row; Play/Pause (focused), Chapters, Favourite, Subtitles, Audio, Quality, Next episode, Stats.
  - Catch-up: the film controls under "CATCH-UP · programme · channel · day time", with Watch live first and no Favourite.
- **Up/Down** (Live TV) change channel in the channel panel's list, with or without the controls.
- **Left/Right** (Live TV, no controls) open the channel panel over the video; Left/Right change tabs (Recent ↔ Favourites), OK tunes, Back closes.
- **Left/Right** (films and episodes, no controls or on the progress bar): a press jumps 10 s; hold to move a scrub cursor faster and faster (up to about 10 minutes each second), then release or press OK to seek. Back cancels. **Rewind / Fast-forward** move the same cursor, 10 s for each press.
- **Play/Pause** pauses and resumes. **Back** hides stats and controls, else leaves the player (full-screen Live TV: to the preview).
- The live banner (LIVE · channel, Now with progress, Next) shows for 3 s after a channel change and with the controls. Only a Nerd sees the resolution and codec.

### Mobile Controls

- **Tap** shows or hides the controls (5 s): title and resolution/codec; −1 min / play-pause / +5 min and a seek slider (films and episodes); Audio, Subtitles, Quality, Favourite, Stats, Info, Next episode.
- **Double-tap** the left or right 40 % to seek 10 s back or forward; each more tap on that side within 0.7 s adds 10 s, also during buffering. A pill shows the seconds and the target time ("12:40 / 47:00"); the seek bar moves there at once.
- **Swipe up/down** changes channel (Live TV) with a 3 s message. **Swipe right** from the left edge opens the category's channels, **swipe left** from the right edge the Recent channels; a pick tunes and closes. Swipes from the outer 10 % of the screen (system gestures) are ignored.
- The player turns the phone to landscape; the rest of the app is portrait. Picture-in-picture starts when you leave the app during playback.

### Shared

- **Programme info (Live TV):** the current programme with time and progress, and the next one, when guide data exists.
- **Track selection:** audio, subtitle and quality lists with the active row marked. A pick saves the audio or subtitle track for the item; a new episode with no choice takes the series' last choice. A title with no choice starts on its own default tracks (Subtitles Off does not carry over). Leaving the player does not save the tracks.
  - **Profile languages** (films and episodes): with no saved choice, tracks follow the profile's Audio Language and Subtitle Language (see [Profiles](#profiles) → A profile's page). Order: the item's choice, the series' choice, the profile's languages, the stream's default. These picks are not saved, so a later setting change applies. Live TV and catch-up keep the stream's tracks, English audio first.
  - **Audio:** the first track in the profile's language; else the original (TMDB's original language, else a "VO" track, else the default). No audio language: English first. Never commentary or audio description.
  - **A track's language** is its code, else its label ("VFF", "TrueFrench", "Français", "ENG"), else for the only audio track the title's code ("FR - …"); a title tagged "VOSTFR" or "ENG-SUB" has original audio.
  - **Subtitles:** Stream Default, Off, or a language. With **Only When the Audio Is in Another Language** on, the language shows only when the audio is known and different; off, it always shows. "None" still shows a forced track in the audio's language. A deaf and hard of hearing (SDH) track is used only when no other track has the language.
  - A Jellyfin item that the server converts plays the server's audio choice.
- **Night Audio** (TV and phone, all video, all sources): a switch first in the Audio dialog. Loud sounds are quieter and speech is clearer (centre channel louder with 5.1 or more). It fades in and out with no click or new buffering. While on, surround bitstreams (AC-3, E-AC-3, DTS, TrueHD) are decoded on the device; a change restarts such a stream at its position, and Atmos and DTS:X objects are lost (the switch says so on a device with passthrough). When on: a dot on the Audio button and a moon on the TV live banner. One setting for each device, not synced; it stays on until you turn it off, with no PIN. Stats for Nerds shows the output (**PCM** or **passthrough AC3**) and the gain.
- **Resume:** the position of films and episodes is saved while playing and on exit. A title resumes after its first 2 %, until it counts as watched in the last 12 % or 90 s, whichever is longer; the Up next card appears there too (at most 4 minutes before the end). It then leaves Continue watching (Start over plays it again). Live TV positions are not saved.
- **Slow connection:** "Connection too slow for this video (needs ~60 Mbps, getting ~20 Mbps)" when playback stops to buffer and the connection is too slow (without numbers when the stream gives no bitrate, on the second stop within 2 minutes). It goes after a minute without a stop.
- **The wait:** while loading or buffering, a picture shows in place of "Buffering…": an **iris** for a film, a **film reel** for an episode, a **ring** round the channel's logo (or name) for a channel and catch-up. It fills or turns with the buffer and goes amber when the connection is slower than the stream. The logo or name shows at the top left. When a stream waits again, its last frame stays, and the picture takes a colour from it. The Live TV preview (TV) and the phone's dock show the ring too. Screen readers hear "Buffering" and "Tuning <channel>".
- **Stream info banner (TV):** at the start and after a channel change, it stays for the wait and hides 3 s after the picture starts; buffering during a stream does not open it.
- **Buffering details (Nerd):** under the wait picture (not in picture-in-picture), a bar of video held against video needed and the wait time ("1.4 / 2.5 s · 6 s"); the connection, speed, stream need (amber when too slow) and server ("Ethernet · ↓ 1.2 Mbps · stream needs 4.8 Mbps · panel-a.example"); after a failed load, an amber line ("2 errors · HTTP 503 · 3.4 MB received"). Also under the TV tuning ring in full screen.
- **Stalled connection:** a minute with no data stops with "Connection lost: no data for a minute…" and Retry.
- **Live reconnects:** when a live MPEG-TS connection drops or the server ends it, the app reconnects at the live point at once, with the last frame on screen and no error; a server that keeps dropping ends in an error. The app also reconnects a live stream that stops moving.
- **Unsupported formats:** video with no decoder on the device (Dolby Vision profile 5 on most devices) or beyond it (8K on a 4K device) stops with "Video codec not supported on this device: <codec>".
- **Shared logins (Xtream):** a source with extra logins (Edit Source → Logins) plays on the first free login, the last used first, then the main login (about half a second). When the panel gives no status (no answer, or an error page), the app tries a login that was not refused in the last 6 minutes. A channel change keeps the login in use. When the panel refuses a login as busy, the stream moves at once to another free login at the same position, and the refused login is skipped for 6 minutes. With none free, it tries a login that the panel gave no status for. With none left, the app tries again every 20 s for up to 6 minutes. The message says that all N logins are in use only when the panel said so. Else it says that the provider refused the stream, which providers can do for a few minutes after the internet address changes (a VPN, mobile data). When the provider refuses a stream with HTTP 403 or 405, the stream moves once to another login, and each login is tried only one time in a playback. When no other login is left to try and the stream has not played, playback stops at once with Retry and "The provider refused this stream on every login." (with one login, or when the panel offered no other login: "The provider refused this stream. Your subscription may have expired."); a Nerd also sees the HTTP status. A stream that played and then was refused gets the usual retries.
- **Buffering** adapts to Wi-Fi or mobile data and to live or on-demand video, with no restart ([DESIGN.md](../developer/DESIGN.md#buffer-strategy)).

### Match Frame Rate (TV)

Settings → This Device → **Match Frame Rate** (off by default; per device, not synced or exported). The full-screen player sets the display's refresh rate to fit the video: 24 fps at 24 Hz, 23.976 fps at 23.976 Hz (else 24 Hz), 25 fps at 50 Hz. The resolution does not change.

- Over HDMI the screen goes black for a few seconds at a change. A film pauses until the display is ready (at most 6 s); a paused film stays paused.
- Live TV never waits and changes only between the 24, 50 and 60 Hz families, so channel changes in one family keep the mode. A live rate is known about 2 s after the start.
- Back from the player gives the display its system mode again. The Live TV preview never changes the mode, nor does a TV with one rate.
- On Android 12 and later, the system's Match Content Frame Rate set to Never turns it off; "Seamless only" and "Always" allow it.

### Stats for Nerds

TV: the Stats button (every profile) hides the controls and opens a panel at the top right that does not take focus. Up/Down scroll it when it is taller than the screen ("▲ ▼ to scroll"); Left/Right and a single OK do nothing, so nothing behind it moves. Double-OK or Back hides it; media keys still work. Phone: the Stats button, closed with X. It updates every second.

- **NAME:** the raw name (and the series' raw name); with extra logins, the login in use ("Login 2 of 3").
- **VIDEO:** codec, decoder (hardware or software), resolution, frame rate ("23.976 fps", or "25.00 fps (measured)"), bitrate. TV also: **Display** ("3840×2160 · 59.94 Hz", "(matched)" when Match Frame Rate set it) and **Modes** ("23.976, 24, 50, 59.94, 60 Hz").
- **AUDIO:** codec, decoder (none during passthrough), sample rate, channels, bitrate.
- **NETWORK:** connection (Ethernet, Wi-Fi, Mobile data, VPN); **Receiving** (last 10 s; low when the buffer is full); **Link Speed** (the player's estimate, updated after each transfer); **Keeping up** ("No" in red while the slow-connection rule applies, else "Yes" in green); buffer ("41s (to 1:00)"); rebuffers; quality changes.
- **PLAYBACK:** position, length. **PERFORMANCE:** dropped frames (green < 0.5 %, yellow < 2 %, red), drop rate. **APP:** memory (green < 60 %, yellow < 85 %, red), garbage collections, skipped frames.
- **STREAM:** Live/VOD, retries, health (healthy / unstable / degraded), uptime, URL. **DEVICE:** model, API level. **Footer:** build time, git hash, device type.

---

## Watch State

The app keeps position and watched status for good. Items in Recent (This Device) sets only how many cards show. This applies to Xtream, SMB, Local and Remote M3U; Jellyfin keeps this state on its server.

- **Mark watched / unwatched** (not Jellyfin): on film details, an episode's menu, a season or show on the episodes screen, row actions and search results. Marking never adds to Recent. Only "mark unwatched" clears watched; a short replay does not.
- **Other copies (Xtream only):** when you watch one copy of a title (another language or quality), all copies with the same TMDB title show as watched; episodes match by season and number. Unmarking works the same way.

## Virtual Categories

These come before the source's categories. On TV they are tabs above the list, after a tab for the category you picked last; a section opened again from the rail or Home starts on Recent.

| Category | Shown | Contents |
|----------|-------|----------|
| **Recent** | Always | All you watched, newest first; titles in progress also show in Home's Continue watching. One card per series, and one per film title on a source (removing it removes all entries of that title). **Live:** a channel you pick goes in after the watch delay (10 s by default), a channel you zap onto (Up/Down in full screen, a phone swipe) after one minute, a channel opened full screen from the preview at once. Only time with a picture counts. On Remote M3U, a channel the playlist no longer has says **Gone from source**, and OK says "<name> is no longer in its source.". On TV, Live TV's Recent is newest first in the list and the panels, with the playing channel first in the preview's panels; in full screen Up/Down keep the order of the first zap. On the phone, the dock's Recent list and the player's channel sheet keep their order while open. **VOD:** after 2 %. Number of cards: Items in Recent (default 25) |
| **Favourites** | Always | Starred items by name, no limit. The name counts favourites gone from their source ("Favourites · 2 gone"). With tags, a row of tags (TV) or chips (phone) shows **All** and each tag; see [Favourite tags](#favourite-tags) |
| **Wishlist** | Films and TV Shows, when the section has a Wishlist title | The [Wishlist](#wishlist) titles of the section, available first, each marked Available or Not available; the name counts new ones |
| **Favourite Categories** | When there are some | Favourite categories |
| **Recent Categories** | When there are some | Categories you browsed, up to 20, each once |
| **Charts** | Films and TV Shows, when TMDB Charts is on (Settings → Sources & Guide), there is a TMDB key and a chart has a title in the profile's sources. Last, so it moves no other tab | The section's TMDB charts (Trending, Popular, Top Rated; kids' charts on a child profile), each under a heading, with the titles of its Home row. A title shows only under its first chart; an empty chart has no heading. Each row has its source badge and opens on its source. When Home's Trending switch is on, Trending also lists titles no source has, marked Not available; these open the TMDB page and have no menu. TV: a trending icon, its name on focus; headings take no focus |

**Content filters apply.** An item whose category the profile hides (on a child profile, adult categories too) is also left out of Recent, Favourites, Continue watching and Home. It comes back when you remove the filter. For a child on Xtream or Jellyfin, see Child Profile.

### Favourite Tags

A profile can tag its favourite channels, films and shows: free text, up to 30 characters, any number per favourite. One set of tags covers all the profile's sources; case does not count ("news" is "News"). A tag exists while a favourite has it.

- **Set:** hold OK or press Menu (TV), or long-press (phone), on a favourite in a list or Home row, then **Tags**. Check the tags, or add one in **New Tag** (phone: **Add**; TV: OK opens the keyboard, Done adds it). **Save** keeps them.
- **Filter:** the Favourites list shows **All** and the section's tags under the tabs (TV) or the chips (phone). One tag at a time; it resets when you leave, or to All when its last favourite loses the tag.
- **Manage Tags** at the row's end: **Rename** a tag everywhere (a rename to an existing tag joins them) or **Delete** it, after a question.
- A favourite keeps its tags after Undo, and when you add it again in the same session.
- Tags sync with the favourite and go into the export. Jellyfin favourites (kept on the server) have no Tags.

**Across the profile's sources.** Each source keeps its own Recent (up to Items in Recent), favourites and Recent Categories. The lists and Continue watching show those of all the profile's Xtream sources together; the film and show lists also show its Jellyfin sources' Recent and Favourites, read from the server (Jellyfin keeps them there). The same title on two sources shows twice. A row opens, plays, is marked and is removed on its own source, and Undo goes back there. Clear Recent clears the section on all the profile's sources. Changes (a play, a live sync) show at once. An M3U, SMB or local source's own lists show only on its Browse entry.

**Source badges** show only on a Nerd profile with more than one source. The source's short name ends the first line of rows in Recent, Favourites and search results, at the right edge, and the title line of Home cards, category lists, search's category results, the phone's All categories list, the copies picker, the search filter's Source rows ("64 results" then the badge) and game sheet channel rows. The Stream Name menu, guide search and the TV Guide show it first. A category named by one tag ("en", "4k") shows that badge ("EN", "4K"). Recent and Favourite Categories rows have no letter tile. Rows of one category have no badge. Film and show details show a **Source** row, also for a Nerd only.

**Short names:** set in Edit Source → Badge → **Short Name** (up to 5 characters; not allowed when another source shows it). Without one, the app uses the shortest start of the name, 3 letters or more, that no other source shares, at most 5 ("streamhub" STR; "lions" and "lionstv" LIONS and LIOTV; "streamhubb" and "streamhubp" STRB and STRP; the same name twice STR and STR2), shown as "STR (automatic)". An automatic name follows renames. The short name syncs with the source. Screen readers, the Source row and the Stream Name menu use the full name.

**Removing on TV.** Hold OK or press Menu on a row or Home card. The menu opens on its first safe action. **Remove from Favourites** and **Remove from Recent** come last, in the danger colour, above Cancel (the phone menu has the same order). With only removals, or for Remove from Wishlist, Cancel has focus. A removal has no confirmation: focus moves to the next item, and "Removed X · Hold OK or press Menu to undo" shows under the list for 10 s. Recent and Favourites have an **edit mode** (pencil in the header): OK removes a row, Back ends it; Recent's edit mode adds **Clear Recent** (this section, all the profile's sources, asks once). Home's Continue Watching, Channels and favourite rows have the same menu, with Mark as watched on films and Mark show as watched / unwatched on favourite shows.

**Key hints on TV.** A line at the bottom right shows the keys that work on the screen, each key in a chip:

- Live TV browse: "[OK] Watch [◀] Categories [Hold OK] Options"
- Film and show lists: "[OK] Open [◀] Categories [Hold OK] Options"
- Live TV preview: "[OK] Play [OK again] Full screen [Hold OK] Options"
- Home, Episodes (episode in focus), Search results: "[OK] Open [Hold OK] Options"
- TV Guide: "[OK] Open [CH ▲▼] Page [Hold OK] Options"

Hold OK is not shown where it does nothing (a child profile, Jellyfin episodes). The line takes no focus, covers no row, and hides while Undo or a message shows. Not on the player, Settings or dialogs.

**Row actions on the phone.** Swipe right for Add to / Remove from Favourites and, on films, episodes and shows (not Jellyfin), Mark (show) as watched / unwatched. Swipe left in Recent or Favourites to remove. A long press opens the same actions, then Cancel; Search results use this menu. Add to Favourites is the main button; a removal never is. A removal shows "Removed <title> · Undo" above the dock for 10 s (also from a Search result, a category chip's long press and the swipe's star) until the screen changes. Other short messages ("Joined", a source to sign in, a link no app opens) show there too, not as a system toast; on TV in a small bar at the bottom centre. **Clear Recent:** with Recent open and not empty, a red bin icon ends the chip row; it asks once. **Home cards:** Continue watching and Channels have Add to (or Remove from) Favourites, then Remove from Recent; favourite rows Remove from Favourites; the Wishlist row Remove from Wishlist; all with Undo (not on a child's Home).

---

## Profiles

**Avatar** (TV and phone): the profile's colour with the lower-case first letter of each word of its name, at most 4 ("Grown-up" is "gu"); a one-word name shows its first 4 letters ("Admin" is "admi"). 4 letters show as 2 above 2. The letters use the Look's title font, as large as fit. The avatar (also on TV's profile picker) is as round as the Look's buttons. An emoji counts as one letter.

**Switching:** on TV, "Who's Watching?" shows at launch with more than one profile, and from the rail's profile item. On the phone, the avatar in each tab's header opens a menu with the profiles and Settings. A profile's page in Settings → Profiles has **Switch to this profile**. TV then opens Home; the phone opens that profile's last tab.

**Profile PIN.** Any profile can have a 4-digit PIN; by default none has one, and nothing asks. Use the **PIN** row on the profile's page: without a PIN, choose one (twice); on your own page, type the current PIN, then **Change PIN** or **Remove PIN** ("Remove the PIN?"). An admin on another profile's page goes straight to those, which resets a forgotten PIN. It syncs per profile; backups leave it out.

**When it asks:** once per session, when you first open an Admin section and the profile in use has a PIN. TV: on Right or OK on the rail row (Cancel stays on the rail); phone: before the section opens (Cancel stays on Settings). An open Admin section closes when the session locks. Settings, Your Profile and About open freely; protected screens reached another way ask too. Watching never asks; picking a profile asks only to leave a child profile (child lock). The session locks after an hour in the background, and when the profile in use changes.

**Entry:** TV shows four dots over a 3×4 pad (D-pad, or the remote's digit and Delete keys). The phone shows the number keyboard (tap the dots to bring it back). Messages (wrong PIN, tries left, wait) show under the dots.

**PIN on the phone:** on a TV linked by live sync, a PIN check (not a new PIN, not the child lock) has **Use my phone** under the pad. It hides the pad, asks you to open Fijerena on the phone, and moves focus to **Use the TV**. Each linked phone with the app open (or opened while the TV waits) shows "<TV> asks / Enter <profile>'s PIN". The phone checks the PIN with its own try count and sends only "unlocked"; nothing unlocks on the phone. Cancel on the phone shows "Cancelled on the phone." on the TV; after 2 minutes, "No answer from the phone.". A phone ignores a request more than 5 minutes off its clock. Use the TV, a digit key, Cancel or Back close the phone's prompt. All devices of the sync group are trusted. The phone's PIN dialogs block screenshots, recording and the Recents thumbnail.

After 5 wrong PINs each try waits, from 30 s doubling to 15 min. If the only admin forgets its PIN, only another admin or clearing app data helps. The PIN keeps children and guests out; it is not real security.

**Child lock:** off in this version, so no switch asks a PIN, and the Set a PIN row, the no-PIN warning and the last-admin line of Remove PIN do not show. When on, leaving a child profile asks an admin's PIN, and with no admin PIN, turning Child on says "No PIN is set: this child can switch to any profile." with a **Set a PIN ›** row. When another device deletes the child profile in use, this device moves to another child profile, or stays and asks who is watching once; the deletion applies after the next switch.

**Child Profile.** A switch on **Add Profile** (under the colours) and in the **Admin** section of a profile's page. A child profile:

- Sees only kids' categories on Xtream sources and kids' libraries on Jellyfin sources, set by the **Parental Controls** lists below. The filter reads only category and title names, not age ratings; a source with no kids' category shows nothing.
- Never sees adult categories, or titles and channels whose names mark adult content, in any list, Search, More like this, Recent, Favourites or Continue watching. This adds to its own content filters, which stay as they are when you turn Child off.
- On Xtream and Jellyfin, sees in Recent, Favourites, Continue watching and Home only titles known to be in its categories (Jellyfin: libraries); others come back when their category is known. Exceptions still show.
- Is never an admin or a Nerd: turning Child on turns both off. The only admin cannot be a child. When no grown-up is left, the oldest profile becomes one.
- Keeps only Xtream and Jellyfin sources when turned on, unless that leaves none; the Sources pane says "Content filters don't reach this source" under the others.
- Has no Settings (TV and phone). An admin edits its name and PIN on its page.

Child is per profile and synced, and applies at once. No PIN is necessary to make one.

**PIN reminder:** while a child profile exists and no admin has a PIN, Settings → Profiles shows **Set a PIN for Settings** (lock icon) above the profiles. It sets the PIN of the profile in use, and says that without it anyone can change sources, content filters and profiles.

**Parental Controls** (Settings, an Admin section after Profiles, TV and phone). Five word lists set what all child profiles see, the same on all devices:

- **Kids' Categories:** a category shows when its name has a word. Starts with kids, children, family, cartoons, Disney (not Disney+), Pixar, DreamWorks, Ghibli, Nickelodeon enfants, jeunesse, kinder, niños, infantil, bambini, crianças, dzieci, bajki, barn, børn, çocuk, copii, děti, crtani, fëmijë, παιδικά and أطفال.
- **Kids' Film Categories:** the same, for films only (Animation…). Anime and Manga stay hidden.
- **Adult Categories:** never shown. Starts with xxx, adult…, porn…, erotic…, erotik…, nsfw, playboy, sex, sexy, 18+, +18 ("Sussex" and "Kids 4-8" stay).
- **Hidden Titles:** never shown, also in a kids' category: adult labels (xxx, porn…, erotic…, erotik…, nsfw, playboy, "adult content", "adults only", "not suitable for children", "rated r", 18+, +18), adult brands (Brazzers, Dorcel), adult animation and horror (South Park, Family Guy, Rick and Morty, Adult Swim); not "Adults in the Room" or "Sex Education".
- **Exceptions:** a film or series that shows also from a hidden, non-adult category (Pokémon, Doraemon, One Piece, Naruto, Boruto, Dragon Ball, Detective Conan, Sailor Moon, Yu-Gi-Oh). On the phone, its category shows with only those titles.

An entry matches whole words, any case, without accents; `*` at the end matches any ending (`barn*`); `+` is part of a word. **Reset to the app's list** asks first. Each word shows "Matches 70" or "Matches nothing on your sources"; removing one offers Undo. **Check a Source** lists the categories a child sees and does not see on a source. **Content Filters of Each Profile ›** goes to the profiles; a child's page has **Parental Controls ›**; neither asks a PIN. Changes apply at once; when two devices change a list at the same time, the later change replaces it.

**Kids' Home (TV).** A child watches what a grown-up put on its Home, or finds with Search.

- **Home:** avatar and name (and the clock) in the header. Rows: Continue watching, Favourite channels, New Episodes (of shows the child follows; no banner), Favourite shows and films, one size larger. Cards have no actions: Hold OK and Menu do nothing. Empty: "Nothing to watch yet. Ask a grown-up to add something."
- **Rail:** avatar (to switch profile), Home and Search. A Settings screen reached another way closes and goes to Home.
- **Search:** films and shows only ("Search films and shows"); no channels, categories, Guide tab or hidden count; Hold OK does nothing.
- **Closed exits:** pages have no category link and no favourite star; More Like This and a film's collection show only allowed titles in its sources, never a title no source has. The Live TV preview shows only Favourites, with no menu or Guide button; Up/Down go through them. The player has no favourite button.
- **Favourites ›** on the child's page (Admin section): search the child's sources (only what it may see; films, shows, then channels, 20 per section and source) and press OK to star or unstar a title; the row stays. They sync to the child's devices. The value is the count. Continue watching shows all the child played.

**Phone:** a child's Home has only Continue watching and its favourite channels, films and shows. All else is as for other profiles, within kids' categories.

**A profile's page.** **Your Profile** (Settings, all profiles, no PIN) has the personal rows of the profile in use; on the phone they show on Settings itself. A grown-up that is not an admin finds **Add Profile** there. **Settings → Profiles → a profile** ("Edit Profile" on TV) has all rows, with the Admin rows. Changes apply at once; the name when you leave (a blank name is ignored). Only the phone's theme pickers ask for OK. The rows:

- Name, colour, **PIN**, **Nerd**.
- **Look:**
  - **UI Theme:** Custom, Standard, then Aurora (Modern), Balanced, Clay (Calm), Console, Crimson (Bold), Forest (Groove), Indigo (Dial), Meadow (admin only), Meadow dusk, Rounded, Royal (Spotlight), Sharp, Slate. A packaged theme locks Theme and Look and Feel, not Accent Colour or Poster in the Background. Each option shows in its own font and colours. TV previews the option in focus in the pane (OK applies, Back cancels); the phone previews a tapped option (OK saves).
  - **Theme**, **Look and Feel**.
  - **Accent Colour:** see [Themes, Look and Feel, Language](#themes-look-and-feel-language).
  - **Poster in the Background** (on): off hides the blurred title picture behind Home and lists, and the title art on TV Home, which uses less memory.
- **Playback:** **Play Next Episode Automatically**; **Audio Language** (English by default; used when a title has no saved track choice, else the original; see Player → Track selection); **Subtitle Language** (Stream default, Off or a language) with **Only When the Audio Is in Another Language** (on). The language list: English, French and Malagasy, then Arabic, Chinese, Dutch, German, Greek, Hindi, Italian, Japanese, Korean, Polish, Portuguese, Romanian, Russian, Spanish, Swedish, Turkish and Ukrainian (a code set on a newer version also shows). Synced to the profile's devices.
- **Admin** (Settings → Profiles only): **Child Profile**, **Admin** (not on a child), **Sources ›** (with two or more sources), **Content Filters ›**, **Parental Controls ›** (a child).
- **Switch to this profile** and **Delete profile** (not the profile in use or the last one).

**Content Filters ›** (with an Xtream or Jellyfin source) opens the filter editor for this profile and a source (asks which, with two or more). Save stores at once; they apply when the profile is in use.

**Sources ›** turns each source on or off for this profile. A new source is on only for the profile in use; a synced source keeps the profiles it has there. A profile keeps at least one source. There is no source picker: everything covers the profile's sources.

**Adding a profile** asks for a name and colour, and copies the filters and sources of the profile in use. Per profile: favourites, history, search history, sources, content filters, themes, accent colour, poster switch, PIN, Admin, next episode and languages. Shared: the sources themselves, guide sources and other settings. The profile in use is per device; a switch takes a fraction of a second.

**Profile order:** all profile lists are by name in the app's language, ignoring case and accents.

**Roles** (per profile, synced; up to two of three):

- **Child:** kids' filters and Home.
- **Admin:** manages the household and the device (Admin sections, behind its PIN). Set by an admin, or by 7 taps on the version while no profile is an admin.
- **Nerd:** sees statistics, source badges and raw errors; no right to manage. The switch is after the PIN row. An admin sets it on a grown-up; a grown-up on its own page. Admin and Nerd are separate. Malagasy: "Mahay".

**Profile rules.** A **child** has Child Profile on; a **grown-up** is any other; an **admin** is a grown-up with Admin on. The app enforces these:

- A child changes only its colour, themes, accent colour, poster switch and next episode; never its name, PIN, Child Profile, another profile or the device.
- Any grown-up adds a profile with no PIN (name, colour, Child Profile; never an admin). Nobody adds one from the profile picker.
- Only an admin changes another profile, Admin, Child Profile on an existing profile, a profile's sources, content filters or a child's favourites, or deletes a profile.
- Live sync and backup restores never give Admin or Nerd to a child; with no admin left, the oldest grown-up gets Admin.
- On the phone, only an admin sees another profile's page.
- Shared setup (sources, guide sources, TMDB key, Parental Controls, live sync) is admin only; those screens close for anyone else, and guide search shows Guide Sources only to an admin.
- Device settings (Language, Text & Grid Size, Items in Recent, Add a Channel to Recent After, Show Clock, Match Frame Rate, Show Key Input) are admin only (This Device). Any profile changes Reminder Time (Reminders page) and Night Audio (player), also per device. Language and Text & Grid Size are not synced or exported.

## Live Sync

Settings → Sync & Backup → Live Sync (admin only). It keeps profiles, sources, each profile's sources, guide sources, favourites, watch progress, content filters and some settings the same on all devices of a group, through a sync server that you run (Cloudflare Worker or Docker image, in `code/server/`). All data is encrypted on the device; the server sees no content. It is off on a device until you set it up there. Each source is on or off per profile, so sources turned on on two devices before they sync all stay on, as does a source added before the device joins. Watch progress goes at most once a minute while playing (at once on pause, stop or end); other changes within seconds. A closed app catches up when opened.

- **Start a group:** enter the server address (and a setup secret if the server asks).
- **Add a device** (TV: Add icon in the header): a phone scans the member's invite QR code; a TV shows a code for a phone of the group to scan. Codes work once, for 10 minutes.
- **Manage:** last sync, Sync now, Full resync (gets all data again, keeps what is newer here), devices with Rename and Remove, Leave the sync group (local data stays).
- **Device names:** a device joins with its model name ("SHIELD Android TV"). **Rename** names it for the whole group and in "Playback stopped from <device>". Empty goes back to the model name.
- **Device builds:** each device row shows its build, "0.9.20261106024835 · debug · Android 11", with **Older build** when older than the newest; "Build not reported yet" before it reports. A device shows a new build only after it is opened.
- **Device logs:** with **Share Logs with My Sync Group** on (per device, on by default), a device sends its group a masked summary of its Logs (crashes, ANRs, system stops and errors in 7 days, failed server calls in 24 h, last safe mode, newest 20 entries in 14 days), when it comes to the foreground, only when changed or a day old. A crash goes out at the next launch; nothing goes in the background. Off sends an empty report. A device that is not opened sends nothing.
  - **Reading them (Nerd only):** another device's row has a **Logs** action; your own logs are in Settings → About → Logs. **Device Logs** shows "Sent <date, time>", the build, the counts ("2 crashes, 1 ANR in 7 days", "No problems in 7 days" or "Logs not reported yet"), "Failed server calls (24 h): 37", "Started in safe mode <date>", then each entry: time, kind (Crash, ANR, Stopped by the system, Error), source, error and root cause, "This build" or "Before the last update", and the screen; or "No problems reported". TV: focusable cards that scroll. Phone: **Copy** and **Share** in the top bar copy the masked text.
- **Progress:** a pass longer than a second shows "Receiving changes…", "Receiving 1,500 of 4,200" (or "Receiving… 1,500 so far") and "Sending 200 of 640", with a bar on the Live Sync page. Under the server: "Connected: changes arrive at once", "Connecting…", or "Reconnecting in 0:45" with **Reconnect now**. While disconnected and open, a pass runs each minute.
- **After an update** that adds a kind of data (such as followed teams), the device gets all data again once.
- **Now playing:** with **Share What's Playing with My Sync Group** on (per device, off by default), other members' device lists show "Playing · Malcolm X · 42:10 / 2:00:15 · Kid · My IPTV", "Live · BBC World News — Newsday · Kid · My IPTV" (programme when the guide has it) or "Paused · …". The position moves each second. A device silent for 3 minutes shows as idle.
- **Remote Stop (phone only):** **Stop** on another device's playing or paused row, after a confirmation, shows "Stopping…" (or "Couldn't reach <device>" after about 90 s). That device stops only the playback it has on now: it saves the position, goes to Home and shows "Playback stopped from <device>".
- **Send to TV (phone):** the **Send to TV** action sends a film, episode or channel to a TV of the group: on the film page, the show page, the episode menu, list and Home long-press menus, and the player's top bar (not a whole show, category or catch-up). It shows when the group has a TV that supports it.
  - The picker lists TVs as **Open** (seen in the last 90 s), **Not open · Open Fijerena on the TV** or **Needs an update** (older or not reported). With one TV open, it sends at once.
  - The TV shows "<device> sends <title>" (with the position, and "for <profile>" if not in use), **Play** and **Dismiss**, for 60 s; a newer request replaces it. It never plays without Play. It waits behind dialogs and game reminders; on Safe mode, Newer data and Add Source it answers busy. It checks the source, profile and filters first.
  - Play saves what plays, switches to the sender's profile (no PIN) and plays from the phone's position; Back returns. From the phone's player, the phone stops first, which frees a one-connection account.
  - The phone shows "Sent to <TV>…", then "Playing on <TV>", "<TV> dismissed it", "<TV> is busy", "<TV> doesn't have this source", "<profile> isn't on <TV>", "Not allowed on <TV> for <profile>" or, after 20 s, "Couldn't reach <TV>". A TV ignores a request older than 2 minutes (by the server's clock) and never shows one twice.
- **Move to another server** (above Leave, any admin device): disabled with a reason while a device needs an update ("Update first: Living Room TV, Bedroom TV"), another device moves the group, or the last old server is not purged or forgotten. Enter the address, **Check server** (it must be updated; it may ask for a secret), then **Move**. Steps: "Checking the new server…", "Creating the group on the new server…", "Copying 1,200 of 4,000", "Switching to the new server…", "Moved.". A stopped move says so (raw error for a Nerd); **Move to another server** continues it.
  - **Cancel move** asks "The move stops. This device keeps syncing with <old address>. The new server's copy is deleted if it answers.", then shows "Cancelling the move…". After the move is written to the old server: "Other devices may have moved already: the move must finish."
  - Other devices switch when opened. A device that joined during the move reads "This group moved to <address>. Add this device from a device of the group."
  - **Old Server:** admin devices show the old address and "Not moved yet: Living Room TV". **Purge old server** (confirmed, when all have moved) deletes the group's data there, and the row goes on all devices. An old server that cannot delete shows a hint (delete the Docker `data` folder or the Cloudflare Durable Object yourself) and **Forget old server**; so does one that does not answer ("Couldn't reach the old server.").
- **Resilience:** a change that cannot apply waits and retries; altered changes are ignored; reconnects back off; an unreadable sync link resets the device to unlinked.
- **Guide sources:** a guide used by two sources syncs once; one added on two devices becomes one guide (addresses compared without case, a trailing `/` or the default port). Each source's own Xtream guide stays its own. Each device turns a guide on or off for itself (not synced); off stops its refresh and hides it, and Clear guide data frees its space. Update all devices: an older version sees a guide only for its first source.
- A Jellyfin source's login syncs with the source (encrypted); its session does not.
- Not synced: the profile in use, Text & Grid Size, Jellyfin favourites and history.

---

## Settings

Settings has three parts: **Your Profile**, the five **Admin** sections (an admin only) and **About**. A setting of the whole household or the whole device is an Admin setting, behind the PIN; a setting of one profile is not. A grown-up that is not an admin sees only Your Profile (its own page and Add Profile) and About (About Fijerena, Device Info, Logs), and nothing asks a PIN.

**A child profile has no Settings:** no Settings item on the TV rail or in the phone's profile menu (both still switch profile). If a child reaches a Settings screen anyway (a restored back stack, a switch to a child while Settings is open), it closes and Home opens. Only an admin adds or edits a source: for anyone else Home asks for a grown-up, Add Source and Edit Source close at once, and a Jellyfin source with no login says "Ask an admin to sign it in".

**There is always an admin.** The Admin sections show as soon as a profile becomes an admin (for example the first profile of a new install). While no profile is an admin, seven taps on the version make the profile in use an admin (see [Admin](#admin)). An admin gives or removes Admin with the switch on each profile's page in Settings → Profiles; the only admin's switch is locked, with a note. When no profile is an admin (after an upgrade, a deletion, a sync or a backup import), the oldest profile gets it back, on every device of the sync group.

**The Admin sections**, in this order: Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup (TV: rail rows under an "Admin" heading; phone: rows under the Admin header). The first section that you open asks the PIN of the profile in use, once per session for all five (see Profile PIN); the rows inside ask nothing more, and Your Profile and About never ask. A section that is open when the session locks again closes. Each section's row says what is in it (Profiles: the profile names); each row in a section says what it applies to: this device, this profile, this source or the sync group.

**TV:** a rail (about 30 % of the width) and the rows of the selected entry beside it; the header shows the profile in use. The rail is Your Profile, the "Admin" heading (not a focus stop) over the five sections, then About. Before the PIN, a section shows only "PIN needed. Press OK to enter it." Choice settings open a one-column picker in the pane, on the current value. Focus rules: [NAVIGATION_GUIDE.md](../developer/NAVIGATION_GUIDE.md).

**Phone:** one scrolling list: Your Profile with the personal rows of the profile in use (each change applies at once, the name when you leave Settings) and, for a grown-up that is not an admin, Add Profile; then the Admin header with the five section rows (a tap asks the PIN and opens the section's page; Parental Controls opens its own screen); then About. Pickers open as dialogs.

**Search:** a search field is at the top of Settings (TV: the rail's first item; phone: the list's first row). It looks in the title and description of every Settings row (also group names and the rows of Live Sync and About Fijerena), in the app language, ignoring case and accents, and needs every word; title matches come first. Each result shows the setting and its page ("Night Audio · This Device"); with no match, "No setting matches". You find only the rows that you can see: no Admin rows for a grown-up that is not an admin, the User-Agent rows only for a Nerd, and conditional rows (Guide Sources, Refresh Charts, Restore from Downloads, Only When the Audio Is in Another Language) only when they show. Opening a result (after the PIN for an Admin page) goes to the row on its page and opens its picker or dialog where it has one (Language, Items in Recent, Add a Channel to Recent After, Reminder Time, DNS over HTTPS, Guide Data Maintenance's actions, the TMDB key); a row with its own screen (Manage Sources, Live Sync, Logs …) opens that screen; Check a Source opens Parental Controls with Check a Source open.

| Entry | Rows |
|-------|------|
| **Your Profile** | Everyone with Settings, no PIN: the personal rows of the profile in use — name, colour, PIN, Nerd; **Look** — UI Theme, Theme, Look and Feel, Accent Colour, Poster in the Background; **Playback** — Play Next Episode Automatically, Audio Language, Subtitle Language (and Only When the Audio Is in Another Language under a language); Add Profile (a grown-up that is not an admin). See [Profiles](#profiles) → A profile's page |
| **Profiles** (Admin) | Profiles (which one this device uses) and Add Profile. Each profile opens its page, where each change applies at once (no Save; the name when you leave, a blank name is dropped): name, colour, PIN; **Look**; **Playback**; **Admin** — Child Profile, its Admin switch, its sources, its content filters for each Xtream or Jellyfin source, a kid's Favourites and Parental Controls; Switch to this profile, Delete |
| **Parental Controls** (Admin) | The five word lists, Check a Source and Content Filters of Each Profile (see Parental Controls under [Profiles](#profiles)) |
| **This Device** (Admin) | Language. Text & Grid Size (TV only): Auto (default: 4K on a 4K screen, HD on 1080p, SD below, shown as "Auto (4K)"), or 8K / 4K / HD / SD (40 / 60 / 80 / 100 %). Items in Recent: 5–100, default 25, the cards in each Recent row. Add a Channel to Recent After: 5 / 10 / 15 / 30 / 60 / 120 s, default 10 (phone: also a custom 5–120 s), so a channel that you only zap past is not added. Reminder Time: at the start, or 5, 10 (default), 15, 30 or 60 minutes before (also on the Reminders page). Show Clock (off by default): the time at the top right of every screen. Night Audio (off): see Player → Shared. Match Frame Rate (TV only, off): see Player → Match Frame Rate (TV). Show Key Input (TV only, off): see Home → Show Key Input. **DNS over HTTPS** (off by default): Off, Cloudflare, Google, Quad9 or Custom (a dialog for an https address with a server name; else the field says so; it keeps the address when you pick Custom again). When on, every call of the app (streams, Xtream, Jellyfin, TMDB, images, guides, sync, sports, the speed test) gets the server's address from that service over HTTPS, so the internet provider cannot read or change the answer; it does not help when the provider blocks the server's address. When the service fails, that lookup uses the device DNS and Logs records it. Home network names (no dot, `.local`, `.lan`, `.home`, `.internal`, `home.arpa`, `fritz.box` …), Remote M3U downloads and the trailer's YouTube calls always use the device DNS. A change applies to the next connection. For a Nerd only, **Use Default User-Agent** (on by default): every call sends `Fijerena/<version> (Android)`, and the trailer sends its browser one; when off, every call (the trailer too) sends **Custom User-Agent** (Jellyfin still names the app in its login header). Turning it off with no text opens the text dialog. Printable ASCII, 300 characters at most; blank means the defaults; it stays when the profile stops being a Nerd. DNS over HTTPS and the User-Agent are not synced or exported (privacy: PRIVACY.md) |
| **Sources & Guide** (Admin) | **Manage Sources** (TV: under the heading Sources), its value the sources of the profile in use: opens Sources (add, edit, copy to another source, delete, guide sources). Under each source's name: its kind and subscription ("Xtream IPTV · Expires … · Max connections …", Trial account, "Not used by this profile"; expired in the error colour) and, for Xtream, its catalogue size on the device ("3,006 channels · 3,008 films · 447 shows"; a kind with 0 left out, hidden channels included). **Guide Sources**: one card per guide source with the sources that use it and its auto-refresh; hidden when no source on the device has live channels. **Guide Data Maintenance** (see [Guide Sources](#guide-sources-epg-management)). **Film and Show Details (TMDB)**: On / Off / Key refused (the TMDB key, below). **TMDB Charts** and **Refresh Charts**. **Sports**. **Shrink Database**, last (its last run's figures for a Nerd, when it removed something) |
| **Sync & Backup** (Admin) | Live Sync (Off, syncing, failed, or when it last synced; opens it); Back Up to a File (sources and their logins, favourites, watch history and settings); Restore from a File; Restore from Downloads (only while a backup waits there) |
| **About** | About Fijerena; Device Info; Logs (everyone with Settings, no PIN) |

- **TMDB key** (TV: a page in the pane; phone: a dialog): no build has a TMDB key, so TMDB is off until you enter your own free key (a v3 API key or a v4 read access token, from themoviedb.org → Settings → API). The page says what TMDB adds and has the key field (hidden), **Test** (accepted, refused or could not reach TMDB), **Save** and **Remove key** (TV: confirmed, never first focus). The key is for the whole app, kept encrypted and sent to the other devices of a sync group in the encrypted envelope; exports never contain it. Without a key the app sends nothing to TMDB and loses only extras: missing plots, years and episode synopses, age ratings, the title logo and TMDB backdrop, and the More like this, Similar and collection rows (the hero uses the source's backdrop or the poster). A key that TMDB refuses counts as no key, with no error on screen, and the row says **Key refused** until you save another. Plots and synopses come in French when the app language is French, else in English.
- **TMDB Charts** (this device's setting, on by default, not synced or exported): the chart rows on Home and the Charts list in Films and TV Shows. When off, neither shows and the app reads no chart. **Refresh Charts** (while on) reads the charts again at once instead of after a day, and says "Charts cleared. Home reads them again." A chart shows at most 20 titles that the profile's Xtream or Jellyfin sources have, in the chart's order. Trending is TMDB's week. Popular is TMDB's popularity among titles with enough votes; shows only when first out in the last five years with an episode in the last year, and no talk, news, soap or reality shows. Top Rated is the best average among titles with many votes, out for a year at least. A **child profile** gets kids' charts with the same names: Trending and Popular only, and no switch for titles that no source has. Kids' Popular: Animation or Family films rated up to PG-13 (US), and Kids or Family shows (no news, reality, soap or talk); kids' Trending: the week's Family films, and Kids or animated Family shows. Titles that the parental controls hide are left out. On TV the child's Home shows them, and the cards open the title's page only.
- **Device Info** (everyone): facts read from the device (no network call except the speed test), refreshed on Refresh. On the phone, Share sends them as text. Nothing secret shows: no passwords, user names, server addresses, IP addresses or Wi-Fi names.
  - **App:** version, build, debug or release, install and update time, the sources of the profile in use by type, number of sources and profiles.
  - **Device:** model, codename, Android and API level, security patch, processor architectures, TV or phone, and the device type (for example NVIDIA Shield, Sony Bravia, or "Phone or tablet").
  - **Memory:** RAM free of total, low-memory state, the app's memory and its limit.
  - **Storage:** free of total, each database, image cache, caches, app files. The image cache row has **Clear Image Cache** (an icon: TV label on focus, phone tooltip): it asks first, clears the posters and logos, says "Image cache cleared" and reads the sizes again.
  - **Display:** current mode, density, supported modes, HDR types.
  - **Video decoders:** each AVC, HEVC, AV1, VP9 and Dolby Vision decoder: hardware or software, largest size and frame rate, HDR and Dolby Vision profiles.
  - **Audio output:** the formats passed through to the receiver (AC3, EAC3, EAC3-JOC, DTS, DTS-HD, TrueHD).
  - **Network:** connection type, internet working, metered, VPN, Private DNS (off, automatic or strict, never the server), DNS over HTTPS (off, the service or Custom, never the address), Wi-Fi link speed and band (Android 12+), estimated bandwidth. **Test internet speed** (an icon on the connection row) downloads from Cloudflare's speed test server for 10 seconds at most (200 MB at most, 50 MB on mobile data) and says, for example, "Download: 38.2 Mbps, enough for 4K" (4K from 20 Mbps, HD from 8 Mbps, else SD only). A Nerd also sees the slowest and fastest second, the time to the first byte and the MB read. Stop or Back stops it.
  - **Power and background:** battery optimisation exemption, standby bucket, background restriction, power source, battery present, charging as Doze sees it (a Shield on mains never counts), deep and light Doze (light from Android 13), battery saver.
  - **Sync:** each source's last catalogue sync (time, duration, result), the last guide refresh, and the state and next run of the background catalogue and guide jobs.
- **About Fijerena** (Settings → About, first row): the version (7 taps turn Admin on while no profile is an admin) with the commit and its date in UTC under it; the line that Fijerena provides and hosts no content; the copyright and licence notice (GPL-3.0-or-later, no warranty, source address). On TV each block is one focusable row.
  - **Links:** Source Code, Privacy Policy (PRIVACY.md, in English) and Report a Problem (GitHub Issues), each a dialog with a QR code and the address (phone: also Open in Browser).
  - **Get the App:** "Get it on" badges for Obtainium (phone app, TV app; each adds its app with the APK filter `fijerena-phone` or `fijerena-tv`) and for GitHub (the latest release page). Phone: three badges side by side, labelled "Phone App", "TV App" and "Both Apps", each opening its QR code dialog with Open in Browser. TV: the rows "Phone App with Obtainium", "TV App with Obtainium" and "Latest Release"; OK shows the QR code for a phone to scan.
  - **Legal:** Terms of Use (TERMS.md: you alone are responsible for the sources you add; also a line under Add Source) and Open-Source Licences.
  - **Credits:** TMDB's logo and attribution, and the sports data credit (ESPN, NHL, MLB).
- **Open-Source Licences:** every library, font and badge image in the app (also FFmpeg in Jellyfin's decoder and the Public Suffix List), with its version and licences. An entry shows its licence texts (TV: a card per paragraph, so the D-pad scrolls); a licence with no text shows its address. It works offline.
- **Shrink Database:** asks first (Shrink or Cancel), then removes the catalogue data, cache files, login files and guide sources of deleted sources, and compacts the catalogue database. It never touches favourites or watch history. Its row shows the last run's time, rows and bytes.
- **Logs** (Settings → About; everyone with Settings, no PIN), newest first: the crash log; the last 500 server calls that failed ("No answer from panel-b.example", "HTTP 403 from …", with the address and the error); what the player's streams did (errors with their causes, reconnects with the reason, and waits of 1 s or more: how long, why, and whether playback came back); and Android's record of why the app last closed (ANR, crash, low-memory kill). A new crash entry names the screen on top ("… · guide refresh failed · screen: MovieDetails"). Clear also sets the start of the device report to the sync group (see Live Sync → Device logs). On the phone, Share sends the whole log as a text file, and a hold copies one entry.
  - A search field (phone: under the top bar; TV: above the first entry) filters as you type on the title, the detail and the causes, ignoring case; with no match, "No results found". Share still sends the whole log.
  - An entry with a stack trace shows one line with the root cause (for example "SocketTimeoutException: timeout") and a chevron; a tap or OK opens the chain of exceptions, one line each, and closes it again. Copy and Share keep the full stack trace, also for failed server calls.
  - Logins are masked (`***`) everywhere: Xtream user name and password in stream addresses, password and token parameters, `user:password@` in addresses. See [RUN_GUIDE.md](../developer/RUN_GUIDE.md) → Crash Log and Logs.

### Edit Source (Per-Source Settings)

The connection form (the type shows read-only; TV: the left column), then (TV: the right column):

| Section | Settings |
|---------|----------|
| Badge (editing only) | Short Name: what the source's badge shows, up to 5 characters; empty makes one from the name ("(automatic)"); a short name that another source uses is refused |
| Logins (Xtream, editing only) | The main login and any extra logins on the same panel, each with its status (expiry date, "Not active", "Password needed" when this device has no password for it). The status is yellow with 15 days or fewer left, red with 7 or fewer or once expired (whole days, device time zone); normal when unlimited or unknown. Manage Sources shows red only once expired. **Add login** (an icon) checks that the login signs in and is on the same server, else says why ("on a different server", "didn't accept this username and password", a user name already there). Make main swaps a login with the main one; Remove on the main login makes the next one main; you cannot remove the last login. Live sync sends extra logins and their passwords to linked devices, and Copy To copies them with the connection. Update every device first: an older version that saves the source drops them. Playback: see Player → Shared logins |
| Guide (sources with live channels) | Xtream: **Provides a guide** — whether the source's own guide is a guide source. It starts on and turns off when the guide comes back empty and never had channels, until you set it (an empty download of a guide that had channels is an error of that guide, "came back empty": the old guide stays). Off disables that guide source and keeps its stats. **Guide Sources ›** (count and last refresh): this source's guide sources |
| Advanced (Xtream, editing only) | Stream output format for Live TV: Auto (default: m3u8 on mobile data when the server offers it, else ts; when the server refuses a live m3u8 stream, it plays as ts, and Auto keeps ts for that server until the app restarts), m3u8 or ts. Playlist type: m3u_plus or simple. Saved at once |
| Library Data | Item counts per content type. Xtream: "Last sync: finished at … • took …" (or "Last sync: never") and what it changed ("No changes since last sync", or "N added • N updated • N removed"); after a failed sync, "Last failure: …" with date, time and reason, and "Failures since last success: N", until a sync succeeds; **Sync data now** |
| Danger Zone | "Danger Zone ›" opens its own page (phone: full screen; TV: in place of the settings column), so no stray tap or OK reaches its actions: clear all favourites, clear all progress, clear the cached library (all, or one content type), each confirmed |

A failed catalogue download deletes nothing. The app tries again after a network or server failure, not after a refused login. The message names the cause ("The server took too long").

**A cut-off list:** when the server cuts off the list of channels, films or shows, the sync keeps what it read and reads the list again one category at a time. When all categories are complete, the sync succeeds and removes what the source no longer has; when a category fails, nothing is deleted and the sync fails (a Nerd sees the list, the cut and the category). Logs has an entry for each ("catalogue sync: get_vod_streams fetched by category", or "… cut off").

### Export / Import

Settings → Sync & Backup, through the system file picker.

- **Exported:** every source (name, URL, user name, type, configuration, settings with the content filters of the profile in use, and whether the profile uses it); each guide source once, with its sources and auto-refresh, except an Xtream source's own guide (its address contains the login; the source adds it again at its next login); favourites, favourite categories and watch state of each source; the theme, Look and Feel, accent colour, Admin and Nerd switches of the profile in use (Admin and Nerd are imported only on a grown-up's profile). Text & Grid Size and the language stay on the device (an older file's text size is ignored). A file with no Look and Feel or no accent colour leaves it as it is. When an older file has the guide auto-refresh off, its guide sources come in with auto-refresh Off.
- **Not exported:** passwords, caches, guide programme data. A guide source added by hand is exported as typed, so a password in its URL is in the file.
- **Import:** "Select What to Import" — General settings, Sources, Guide sources, Favourites (with favourite categories and watch state); only the checked parts come in. When a source name exists already: **Overwrite** (update it in place), **Duplicate** (add it with an `(imported)` suffix) or **Skip**. Guide sources merge by URL: an existing guide gets the file's sources that it does not have yet; sources that are not on the device are left out, and an Xtream source's own guide is never merged. Favourites merge; duplicates are skipped. A file that cannot be read says "Import failed" with a plain reason ("This file isn't a Fijerena settings file."; the raw error only for a Nerd). An added or overwritten source is on or off for the profile in use as in the file. You must enter the passwords again.

---

## Themes, Look and Feel, Language

Each profile has its own **colour theme** and **Look and Feel** (its page → Look). Both pickers are in alphabetical order in the app's language; each theme shows four dots of its colours, and each Look's row is drawn in that Look. Live sync takes the profile's look to every device, a new profile starts with the look of the profile in use, and both apps change look when you pick a profile ("Who's Watching?" shows the look of the profile last in use).

Buttons are main, other or danger. On TV, buttons without focus look quiet (a danger label in the danger colour), and the focused button takes the focus fill. On the phone, the main action has the accent fill and a danger button the danger fill.

- **Themes** (all dark unless stated): Deep night (default, electric blue), Midnight (navy into black, ice blue), Ember (warm charcoal, amber), Graphite (neutral greys, lime), Amethyst (plum into black, violet) — those five with a gradient ground — Aurora (neon green), Crimson (strong red), Forest (bright green), Royal (deep navy, royal blue), Clay (warm charcoal, terracotta), Pure black (near-white on black), Slate (plain dark grey, light blue), Indigo (indigo with a soft glow, white accent, yellow badges and TV focus), Console (flat black, orange and lavender, pale cream TV focus), Meadow dusk (a painted night sky over dark hills, amber). **Daylight** and **Meadow** (a painted day sky over green hills, cream and moss) are light, for testing, and only an admin can pick them; a profile that has one keeps it. Themes change without a restart. Palettes: [DESIGN.md](../developer/DESIGN.md#palettes).
- **Accent Colour** (per profile, after Look and Feel): **Theme Default** (the theme's own accent; the default) or one of 8 colours: Blue, Red, Green, Orange, Gold, Cyan, Purple and Pink. The colour replaces the theme's accent everywhere: main buttons, switches that are on, focus marks, the clock and the selected tab. Each colour has a bright tone for the dark themes and a deep tone for the light themes, and its text is black or white so that it reads on it (at least 4.5:1). Each option shows a dot of its colour on the profile's theme, with a check mark on the chosen one. A packaged UI theme does not change it. TV previews the colour in focus in the pane (OK applies, Back cancels); on the phone a tap applies it. Synced, exported and copied to a new profile with the rest of the look.
- **Look and feel**, independent of the theme: corners, fonts, focus zoom and outline, and the dialog position (phone only; TV dialogs stay centred). **Modern** (default: Manrope titles over Inter, 12 dp corners), **Balanced** (IBM Plex Sans), **Bold** (Inter, bold titles, 4 dp corners, white focus outline), **Calm** (Source Serif 4 titles over Inter, soft 10 dp corners, a quiet focus with little zoom), **Cinema** (Source Serif 4 titles over Inter, 4 dp corners), **Console** (Antonio titles and labels in capitals over Inter, pill buttons, no focus zoom or glow; on TV a thin frame with bars down the left and across the top), **Dial** (Manrope over Inter, 12 dp cards, pill buttons and chips, spaced-capital chip labels, a focus lift with a shadow), **Grotesk** (Space Grotesk, square corners), **Groove** (Manrope, pill buttons and chips, bottom-sheet dialogs), **Meadow** (Klee One titles over Zen Maru Gothic, round corners, a gentle lift), **Rounded** (Nunito, pill buttons, bottom-sheet dialogs), **Sharp** (Barlow Condensed titles over Barlow, square corners, full-screen dialogs, outline focus with no zoom), **Soft** (Lexend, 18 dp corners), **Spotlight** (Nunito, spaced-capital labels, 6 dp corners, a focus outline with a lift and a glow) and **Standard** (the system font). The fonts ship under their open licences.
- **Language:** English (default), French and Malagasy, each named in its own language. Text with no translation shows in English. Theme and Look names are translated.
- **Dates and times** (TV and phone): day headers in lists (Search the guide, Sports, the TV Guide header) say Today, Tomorrow, Yesterday, else the full date ("Tuesday, 3 November 2026"); compact places (guide date tabs, game lines, programme details, catch-up, the watch question) use the same words, else the short date ("Tue 3 Nov"). Times follow the device's 12/24-hour setting. Malagasy has its own day and month names.

## Admin

Per profile, off for a new profile. **To turn it on, tap the version on Settings → About → About Fijerena 7 times** (the last three taps count down); this works for the profile in use, only while no profile is an admin (see Profile PIN). An admin gives or removes it with the **Admin** switch on a profile's page in Settings → Profiles. An admin gets:

- The five Admin sections of Settings, behind its PIN (see [Settings](#settings))
- Home's "Updated …" time in the sources' status line
- Restore from Downloads (while a backup waits there)

## Nerd

Per profile, off for a new profile; a child is never a Nerd. A Nerd sees the stats and extra information; an admin who is not a Nerd does not, and Nerd gives no Admin right. A Nerd sees:

- Source badges and Source rows: in lists, on Home cards, in pickers and in Search's source filter; the Source row on film, show and episode details
- The TMDB id row on film, show and episode details
- The raw error text under the plain message (adding a source, Jellyfin and extra logins, the guide, guide sources, catalogue sync, live sync, imports, the player, TMDB, sports), logins masked as in Logs
- The source type next to each source in Home's sources sheet
- Payload size and fetch time beside a category's item count (TV)
- The TV guide's stats line and the phone guide's stats; programme and channel counts in Search the guide
- Search: the stats line, the sources whose search failed, TMDB's raw error, and "N hidden" (matches that the category filters hide)
- Player: on TV, the resolution/codec line; on both apps, what a wait is made of under the wait ring, and the raw error under a playback error
- The last Shrink Database run's figures, when it removed something
- Use Default User-Agent and Custom User-Agent in Admin → This Device (an admin who is a Nerd)

## Resilience

- **Error screens recover on their own:** an error shown while the device was offline tries again once when the network comes back, so a TV that starts before its Wi-Fi recovers without a key press. An error shown while online does not try again by itself (except an account in use elsewhere, below). Every error state looks the same on both apps (title, message, Retry, and Back where the screen has it); on TV, focus goes to Retry. The player's error over the video is its own overlay. Raw error text shows only for a Nerd, masked.
- **Provider's server down:** when a stream fails with a gateway or Cloudflare status (HTTP 502–504, 520–527; 523 = Cloudflare cannot reach the provider's server), the first retries (about 45 s) show "Buffering…". Then the player says "The provider's server isn't responding (HTTP 523). Trying again — playback starts by itself." with Retry and Back. When all attempts fail: "HTTP 523 — Server unavailable. Try again shortly."
- **Account in use on another device:** when the provider refuses a stream because all the account's connections are in use (HTTP 456, 458, 460 or 511), the player says so within seconds and tries again every 20 seconds for up to 6 minutes; playback then starts by itself where it would have resumed. Some providers count a stopped stream for about 5 minutes when the next one comes from a different internet address (mobile data, a VPN), so a change of device is refused for that long; devices on the same address take over at once. After 6 minutes the player asks you to stop playback on the other device, then press Retry.
- **Full disk during a write:** when the storage fills during a catalogue sync, a guide download or a Remote M3U download, the error says "storage almost full", not "network error", nothing tries again, and the guide and catalogue stay as they were.
- **Storage almost full, the message:** every job that stops for space shows: "This device's storage is almost full. Free up space: remove apps that you do not use, or clear the image cache (Settings → About → Device Info) or the guide data (Settings → Sources & Guide → Guide Data Maintenance). Then try again. Automatic updates wait until then." Crash-loop safe mode also shows it while storage is low.
- **Image cache size:** 2 % of the device's storage, from 64 MB to 512 MB (about 160 MB on an 8 GB TV). Clear it in Settings → About → Device Info.
- **Not enough space for a job:** before a large write (a guide download or import, a guide search rebuild, a catalogue sync, a Remote M3U download), the app checks the free space. Without enough, the job does not start or try again, the source shows "storage almost full" (a Nerd also sees "Need 450 MB, 180 MB free"), and its guide or catalogue stays as it was. When space is low, a guide refresh imports each source directly into the live guide if there is space for that source.
- **Connection slots (Xtream):** a stream that nobody watches never keeps or opens one of the provider's connections. When the network comes back, only a stream that a screen still shows reconnects; a reconnect while paused waits for Play; stopping or switching closes the stream's request at once. On the phone, stopping removes the stream from the media session, so a headset, a car or the media controls cannot start it again with no screen. A film paused for 5 minutes stops its stream, stays Paused on screen and opens again where it was on Play.
- **Crash-loop safe mode:** when the app closes soon after start three times within 10 minutes, the next launch opens a safe-mode screen instead of Home and skips the start-up work that could be the cause (the guide, catalogue sync, live sync and others). **Continue** restarts normally; **Clear caches** (confirmed) removes the guide index, the downloaded catalogues and the poster cache, and keeps sources, profiles, favourites and watch history; **Show logs** opens Logs. With Share Logs with My Sync Group on, **Send logs to my sync group** (an icon: TV after Show logs, phone in the top bar) sends this device's report once and says "Logs sent to your sync group." or "Couldn't send the logs." See [RUN_GUIDE.md](../developer/RUN_GUIDE.md) → Crash-Loop Safe Mode.
- **Data from a newer version:** when a newer version of Fijerena saved this device's sources (an older build installed over a newer one, or a newer backup restored), the app shows a screen that says so instead of crashing at each start. **Close** leaves everything as it is (install the newer version); **Reset sources** (confirmed) keeps the sources database as a backup and restarts with no sources, and keeps favourites and watch history.

