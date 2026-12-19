# Release Notes

## Version: 2026.12.19.01

- (TV) **Less memory in playback:** the Home and browse backdrop no longer uses a full-screen GPU blur on any Android version, so video uses about 50 MB less graphics memory.
- (TV, Phone) **Images freed in the player:** the full-screen player empties the decoded poster images from memory when it opens, and screens load them again from the disk cache when you go back.
- (TV, Phone) **Guide refresh waits for playback:** the guide refresh no longer starts while video plays and tries again after 5 minutes, and the guide database frees its memory after each refresh.
- (TV, Phone) **Devices with 2.5 GiB of RAM or less:** these devices now use a smaller image cache, a smaller guide database cache and smaller player buffers.
- (TV, Phone) **Film buffer on Wi-Fi:** a film now buffers up to 40 seconds ahead instead of 60 seconds, which uses less memory.
- (Docs) **TV playback memory plan:** the plan records the memory results measured on a Shield TV against a reference app.

## Version: 2026.12.18.02

- (TV, Phone) **SMB playback and browsing:** SMB now reconnects only on real connection or session errors, so seeking or a bad folder no longer drops a healthy share.
- (Phone) **Local M3U read errors:** a Local source whose M3U file fails while being read still shows its readable folders and warns that one file could not be read.

## Version: 2026.12.18.01

- (TV, Phone) **SMB shares:** you can add a home NAS share to browse its folders, search by file name and play its videos with seeking and subtitle files, and the source syncs to your other devices.
- (Phone) **Local files:** you can add video folders and an M3U file that stay on the phone and never sync, export, go to Send to TV or show in Share what's playing.
- (Phone) **Unreadable Local folder:** a Local source whose folder or file the phone can no longer read still shows the folders that work and says that some are missing.
- (TV, Phone) **Subtitle files:** an SMB or Local video shows the subtitle files next to it (`.srt`, `.ass`, `.ssa`, `.vtt`, with the same name or a language such as `.en.srt`) in its subtitle list.
- (TV, Phone) **Skipped folders:** SMB and Local lists skip folders whose name starts with a symbol other than `_` (such as `@eaDir`, `#recycle` or `[Kids]`) and system folders such as `System Volume Information`.
- (TV, Phone) **Accents in search:** search, result ranking and the phone category filter now ignore accents, so "ecole" finds "École" and the reverse.
- (Developers) **Sync server in releases:** `scripts/release.sh` now deploys the sync server on a stable release when its code changed since the last stable tag.
- (Docs) **SMB and Local files:** FEATURES.md, DESIGN.md, DATABASE_SCHEMA.md and the plan describe the new sources, the folder rule and the device-only rules.

## Version: 2026.12.16.01

- (TV, Phone) **Removed sync device:** a device removed from its sync group now turns Live Sync off by itself, stops calling the server, records it in Logs and shows a one-time notice.
- (Sync server) **Revoked device response:** requests from a revoked device now answer 401 with `revoked: true`, distinct from an unknown token or empty database.

## Version: 2026.12.14.02

- (TV, Phone) **Profile switch:** the Wanted list and New Episodes no longer show the previous profile's titles for a moment after a switch.

## Version: 2026.12.14.01

- (TV, Phone) **Profile switch:** switching to a child profile from Settings, or pressing Back during a switch, no longer leaves the previous profile's history, Continue Watching and favourites on screen.
- (TV, Phone) **Malagasy:** the Watch Now button says "Jereo izao" and the Recent Channels row says "Vao nojerena farany".

## Version: 2026.12.13.01

- (TV, Phone) **TMDB link and keywords:** the Details tab of a film or show now shows TMDB's keywords and a link to the title's TMDB page, for every profile. On the phone, the link opens in the browser. On TV, OK on the link shows a QR code to open the page on a phone. This replaces the TMDB id that only a Nerd saw.

## Version: 2026.12.12.03

- (TV, Phone) **Jellyfin films in a collection:** a Jellyfin source showed a collection (for example "Kung Fu Panda Collection") in place of the films in it, so those films were missing. Each film now shows on its own; the next sync of the source adds them.

## Version: 2026.12.12.02

- (TV, Phone) **TMDB id for a Nerd:** the page of a film or show that is not in your sources now shows its TMDB id in Details for a Nerd, as the film and show pages already do.

## Version: 2026.12.12.01

- (TV) **Top-of-hour clock:** the player's clock is now twice as large and shows from 15 seconds before the hour until 15 seconds after it (was 30 seconds before until 90 seconds after).

## Version: 2026.12.10.01

- (TV, Phone) **One language on screen:** when the profile changed while the app was not on screen (for example a profile switch from another device), the app could show some text in the new profile's language and the rest in the old one. The screen now restarts in the profile's language when it comes back.

## Version: 2026.12.09.02

- (TV, Phone) **Jellyfin films on a slow connection:** before a Jellyfin film starts, the app now measures the connection to the server (about a second, then kept for 10 minutes) and asks Jellyfin for a stream that fits in 70% of it. On a slow line Jellyfin sends a lighter version, so a heavy 4K film starts and plays without stops; on a fast line, such as a wired TV, nothing changes. Stats for Nerds shows the limit on the Method line, for example "Transcode, limit 16 Mbps".
- (Phone) **Stats for Nerds:** a long value no longer touches its label.

## Version: 2026.12.09.01

- (TV, Phone) **Fewer stops on a slow connection:** when a film stops to buffer again and again, the app now waits longer each time before it plays on: 1.5 seconds after the first stop, then 3 seconds, then 6 seconds at most (on mobile data 2.5 seconds, then 5, then 6). The next film, or a stop more than 2 minutes after the last one, starts with the short wait again. On a connection that is fast enough nothing changes.

## Version: 2026.12.08.02

- (Phone, TV) **Title logo plate:** a dark title logo on a light plate (for example The Super Mario Bros. Movie) now gets a plate only as wide as the logo, not a bar across the whole screen.

## Version: 2026.12.08.01

- (TV) **Clock plate at start-up:** a clock set to None, Medium or Glass no longer shows the Light plate for one frame when the app starts.

## Version: 2026.12.07.13

- (TV) **Clock Background setting:** choose the plate behind the TV clock and the player's top-of-hour clock in Settings → This Device → Clock Background: None (halo only), Light (default, 30% tint), Medium (50% tint) or Glass.

## Version: 2026.12.07.12

- (TV) **Translucent clock plate:** the top-right clock and date now sit on a 30% translucent plate with a soft halo instead of an opaque glass plate, so artwork shows through while the text stays readable. The player's top-of-hour clock at the top left uses the same plate (time only).

## Version: 2026.12.07.11

- (TV, Phone) **Malagasy wording:** "version" is "Laharana" (About, Device Info, newer-data messages), and "language" is "Teny" in "Tenin'ny feo" and "Tenin'ny dikan-teny". The Live TV label is "Mivantana", Play film is "Alefaso", More Like This is "Ohatra an'ity", Look is "Endrika", and "format" is "Karazana". Watched is "Efa hita" and unwatched is "Mbola tsy hita" everywhere (marks, the badge, messages), and a season is "Andiany faha-3". Many sentences no longer carry a needless "izy" ("it"), and "fafao ianao" is now "fafao".

## Version: 2026.12.07.10

- (TV, Phone) **Times left follow the language:** "2h 15m left" and "37m remaining" take their unit letters and word order from the language. In Malagasy they read "2o15m sisa" and "37m sisa". Film and episode lengths follow too.
- (Phone) **Chart places under the genre:** the places a film or show has in the charts are small text under the genre, side by side while they fit. They no longer sit beside the title logo, so the logo keeps its full size and the art its whole picture. TV is as before.
- (TV, Phone) **More Malagasy wording:** TV shows are "Tantara mitohy" everywhere. A place in a chart reads "#20: ...", and the chart names are "Sarimihetsika miakatra / kalaza / tian'ny olona" and "Tantara mitohy miakatra / kalaza / tian'ny olona".

## Version: 2026.12.07.09

- (TV) **The profile picker greets everyone:** the "Who's Watching?" title now changes language every second, going through English, French and Malagasy.
- (TV, Phone) **Malagasy wording:** "menu" is now "safidy" and "messages" are "filazana" in the Malagasy texts, and "language" is "teny" (not "fiteny").
- (TV, Phone) **A language for each profile:** a profile's page has a Language row (Same as This Device, English, Malagasy or Français). It is synced with the profile, so it follows you to your other devices. The Language under This Device stays on the device, is not synced, and is used by every profile that has not chosen its own. Switching to a profile with another language restarts the screen in that language.
- (TV, Phone) **One line for each chart:** when a film or show is in more than one chart, each place now has its own line, right-aligned, instead of all on one line.
- (TV) **Clock centred in its plate:** the time and the date are now centred in the clock plate at the top right.

## Version: 2026.12.07.08

- (TV, Phone) **Every subtitle detail in Stats for Nerds:** a new Subtitle section at the bottom of the panel shows the selected subtitle's label, language, format (its name and MIME type) and flags (Default, Forced, Auto-select, SDH, Captions and so on). A subtitle that a Jellyfin server burns in shows its label, language and codec.
- (TV, Phone) **All the charts a title is in:** on a film or show page, the line above the title now lists every chart the title is in, best place first, for example "#2 in Top Rated Films · #14 in Popular Films", where before it showed only the best one.

## Version: 2026.12.07.07

- (TV, Phone) **Subtitle format in Stats for Nerds:** the Subtitles line now names the format after the subtitle, for example "English · SRT" or "en · PGS", so you can tell text subtitles from picture subtitles.
- (TV) **Clock centred in its plate:** the time and date now sit in the middle of the clock plate at the top right.

## Version: 2026.12.07.06

- (TV) **Held OK no longer acts in the options menu:** when you hold OK on a row to open its options (Add to Favourites, Remove from Recent, and so on), the rest of the press no longer runs the first option.
- (TV) **Lists keep up with a held D-pad key:** when you hold Up or Down in a list, the list now scrolls fast enough to keep the focused row in view.

## Version: 2026.12.07.05

- (TV, Phone) **Subtitle in Stats for Nerds:** the panel has a **Subtitles** line with the selected subtitle, Off, or N/A when the stream lists none.
- (TV, Phone) **Version in the About row:** the About Fijerena row in Settings now shows the version number.
- (TV, Phone) **You choose the subtitle on Jellyfin:** the app now tells Jellyfin which subtitle to use, and it is Off until you pick one, so the server no longer burns in a subtitle by itself. The Subtitles list shows all of a film's subtitle tracks, also when the server transcodes it. A pick there loads the film again at the same place.

## Version: 2026.12.07.04

- (TV, Phone) **Image subtitles no longer force a transcode:** a film with Blu-ray (PGS), DVD (VobSub) or DVB subtitles inside the file now direct-plays with the subtitle on, where before Jellyfin burned the subtitle into a transcoded picture (flat colours on HDR films). A separate VobSub file next to the film (.idx and .sub) still makes Jellyfin transcode.

## Version: 2026.12.07.03

- (TV, Phone) **Jellyfin sends what your device can decode:** the app now tells Jellyfin which video codecs and Dolby Vision profiles the device decodes. A file in AV1, or in Dolby Vision profile 5 or 7, that the device cannot decode is now transcoded by the server, where before it showed "Video codec not supported". The picture can look pale on a server with tone mapping off.

## Version: 2026.12.07.02

- (TV, Phone) **Stats for Nerds shows the range and the method:** the Video section has a **Range** line (Dolby Vision profile, HDR10, HLG or SDR) and, for Jellyfin films, a **Method** line (Direct play, Direct stream or Transcode, with the reasons Jellyfin gives).

## Version: 2026.12.07.01

- (TV, Phone) **Sync a source from the list:** the ⋮ menu of an Xtream or Jellyfin source in Sources now has **Sync data now**, as the edit screen already had.

## Version: 2026.12.06.06

- (TV, Phone) **Chart tabs show 100 titles:** each chart tab in Films and TV Shows now lists the first 100 titles of the chart, and shows the titles your sources do not have, marked Not available. The 100 are read when you open the tab, not before. Home's chart rows stay at 20 titles, and Home's Trending switch works as before.

## Version: 2026.12.06.05

- (TV, Phone) **Chart places for more titles:** the app now reads the first 100 titles of each TMDB chart in the background, also those your sources do not have. A film or show page shows its place ("#42 in Popular Films") for any title in the top 100 of Trending, Top Rated or Popular; before, only Trending and Top Rated, and only for what Home had read.

## Version: 2026.12.06.04

- (TV, Phone) **Charts are tabs:** Films and TV Shows now have a tab for each chart (Trending, Popular, Top Rated) instead of one Charts list with headings. A title that is in two charts shows in both.

## Version: 2026.12.06.03

- (TV, Phone) **Clearer times in the devices list:** each other device shows **Active now** (used in the last 5 minutes) or **Last active** (when someone last used the app on it) and, only when the device reached the server later than that, **Last seen** (its last contact of any kind). A device with no use on record shows only Last seen.

## Version: 2026.12.06.02

- (TV, Phone) **A closed device now tells the sync group that it is there:** when its catalogue or guide updates in the background, it sends what is pending, its app version included, at most every 3 hours. It receives nothing. The devices list shows **Last seen** (when someone last used the app) and **Last synced** (when the device last reached the server) for each other device.

## Version: 2026.12.06.01

- (TV, Phone) **The sections of Device Info open and close:** they start closed; tap a title (OK on TV) to open one.
- (Phone) **The sections of the Settings page open and close:** Your Profile, Admin and About start closed. A Settings search result opens its section first.
- (TV, Phone) **Live Sync lists the devices in its status card, in a list that opens and closes:** between the status lines and the buttons, this device first, then the others by name. It starts open.
- (TV, Phone) **The Stream Name menu shows each copy's source to every profile:** a profile with more than one source, a child too, sees the source badge at the end of each copy's name. Other lists still show source badges to a Nerd only.
- (Sync server) **The Cloudflare server has a shorter address.** A sync group moves to it with Move to another server.
- (Developers) **`wrangler.toml` is a template for your own address;** your settings go in an untracked `wrangler.local.toml`, as the server README says.

## Version: 2026.12.05.01

- (TV, Phone) **A child profile sees the Stream Name menu:** film and show pages list the other copies of the title again. Copies with a hidden title stay hidden.

## Version: 2026.12.04.05

- (TV, Phone) **A film or show page shows its place in a chart:** a line above the title, such as "#7 in Trending Films" or "#2 in Top Rated Shows". It shows the better of the two places, and nothing for a title in neither chart.

## Version: 2026.12.04.04

- (TV) **Down from the Home header returns to the cards:** after you scrolled the first row to the right and moved Up to the header, Down did nothing. It now goes back to the card you left.
- (Developers) **The Release workflow builds the TV and phone apps in parallel jobs:** a publish job then waits for Android Build and publishes both APKs.

## Version: 2026.12.04.03

- (TV, Phone) **Large films from some panels no longer stop with a connection reset on Wi-Fi and Ethernet:** the film request (the FFmpeg request) is now used on mobile data over plain HTTP only. Wi-Fi, Ethernet and HTTPS streams (such as Jellyfin) use the standard request. Mobile data sends the same request as before.
- (TV) **The clock sits on a glass plate and is 25% larger:** it no longer blends into a background of a matching colour.
- (TV, Phone) **Accent Colour is part of the UI theme:** a packaged UI theme uses its own accent, and the Accent Colour row unlocks only when the UI Theme is Custom, like Theme and Look and Feel. A profile's chosen accent is kept and applies again under Custom.
- (Developers) **Android Build runs as five parallel jobs:** ktlint and lint, three groups of unit tests and the APK build run on separate runners.
- (Developers) **A pre-push gate runs the affected modules' tests:** `scripts/preflight.sh` runs ktlint and the unit tests of the changed modules and of the modules that depend on them, then the repository checks.
- (Developers) **A beta deploys to the devices in `scripts/deploy-targets.beta.local`;** a stable release still deploys to every device.
- (Developers) **Code comments name no specific device, provider or film.**

## Version: 2026.12.04.03-beta01

- (TV, Phone) **The film request is for plain HTTP on mobile data only:** Wi-Fi, Ethernet and HTTPS streams (such as Jellyfin) use the standard request again. Mobile data over plain HTTP sends the same request as before.
- (TV) **The clock sits on a glass plate and is 25% larger:** it no longer blends into a background of a matching colour.
- (TV, Phone) **Accent Colour is part of the UI theme:** a packaged UI theme uses its own accent, and the Accent Colour row unlocks only when the UI Theme is Custom, like Theme and Look and Feel. A profile's chosen accent is kept and applies again under Custom.

## Version: 2026.12.04.03-beta00

- (TV, Phone) **Large films from some panels no longer stop with a connection reset on Wi-Fi and Ethernet:** the film request no longer asks the server to close the connection there. Mobile data sends the same request as before.
- (Developers) **Code comments name no specific device, provider or film.**

## Version: 2026.12.04.02

- (TV, Phone) **Live MPEG-TS channels play at full speed on mobile data:** a channel set to MPEG-TS (.ts) now sends the same request as a film does (the FFmpeg request, with one extra blank line at the end). On the test phone, the stream test downloaded a live channel at 12.1 Mbps this way, against 1.6 Mbps with a plain request. HLS (.m3u8) channels and catch-up are not changed.
- (TV, Phone) **Auto means MPEG-TS for live channels:** a source set to Auto stream format now plays live channels as MPEG-TS on mobile data too (it chose HLS there before). HLS is still a choice in the source's settings.
- (TV, Phone) **Stream test in Device Info:** for an Admin with Nerd on, after the internet speed test finishes, a Test Last Stream button appears next to Close. If you tap it, the app downloads the last stream four ways, 8 seconds each: the player's own request, a plain OkHttp request, Android's HTTP client, and a bare socket. It shows each speed, the time to the first byte and the amount downloaded, but not the address or the login. The dialog shows "Testing, way 2 of 4…" and its button reads Stop until all four ways have reported. Play the stream first, then run the test. Nothing runs until you tap the button.
- (Developers) **Static checks accepts git's revert messages:** `Revert "…"` and `Reapply "…"` commits pass the commit message check.

## Version: 2026.12.04.01

- (TV, Phone) **Films and channels start sooner, and resume sooner after a stop:** a film now starts after 1 second of video is ready (was 2.5 seconds), and so does a channel on mobile data (was 2.5 seconds). After the picture stops to buffer, a film or a channel waits half as long before it plays on: 1.5 seconds for a film on Wi-Fi (was 3), 2.5 seconds on mobile data (was 5), and for a channel 0.5 seconds on Wi-Fi (was 1) and 2.5 seconds on mobile data (was 5). On a slow line, a film can stop again soon after it starts.

## Version: 0.10.20261204022110

- (TV, Phone) **Films and episodes play at full speed on mobile data:** on some mobile carriers, a film or an episode from a source on plain HTTP arrived at about 1 Mbps and kept stopping, while Product X played the same film at full speed. The app now sends its film request as FFmpeg, the player inside Product X, does: one extra blank line at the end of the request, and the port in the Host line after a redirect. On the test phone, a film then filled 74 seconds of buffer in 33 seconds, with no stops. Wi-Fi, Ethernet, HTTPS sources and live channels are not changed.
- (TV, Phone) **Mobile data tries IPv6 first for streams:** the app now tries a host's IPv6 addresses before its IPv4 addresses, as Product X does, and falls back to IPv4 if IPv6 does not connect. Wi-Fi is not changed.
- (TV, Phone) **Test internet speed asks first on mobile data:** on mobile data or another metered connection, the speed test in Device Info says that it downloads up to 50 MB, and starts only after you tap Start test. On Wi-Fi and Ethernet it starts at once, as before.

## Version: 0.10.20261204015757-beta

- (TV, Phone) **Beta: films and episodes send FFmpeg's exact request bytes:** a capture of Product X and of this app on the same phone, mobile data and film showed the same request except two things: Product X's request ends with one extra blank line, and its redirect request has the host's port in the Host line ("name:80"). Product X read the film at full speed and this app at about 1 Mbps. The app now sends both. If it fixes the slow films on mobile data, Stats for Nerds shows the speed reaching the film's bitrate. It only changes plain-HTTP film and episode requests; HTTPS and live channels are not changed.

## Version: 0.10.20261203235342-beta

- (TV, Phone) **Test internet speed asks first on mobile data:** on mobile data or another metered connection, the speed test in Device Info now says that it downloads up to 50 MB and starts only after you tap Start test. On Wi-Fi and Ethernet it starts at once, as before.
- (Phone) **Beta changes removed:** the "mpv test" icon, the four-way stream test in the speed test, and the NAT64 address handling from the earlier betas are gone. mpv read a stream as slowly as the built-in player did, and the NAT64 handling did not change the speed.
- (TV, Phone) **Beta kept: mobile data tries IPv6 first for streams:** on mobile data, the app now tries a host's IPv6 addresses before its IPv4 addresses, as Product X does, and falls back to IPv4 if IPv6 does not connect. Wi-Fi is not changed. It did not fix the slow films on its own.

## Version: 0.10.20261203231641-beta

- (TV, Phone) **Beta: mobile data tries IPv6 first for streams:** on mobile data, a film, an episode or a channel now connects to its host over IPv6 when the host has an IPv6 address, as Product X does. Before, the app tried IPv4 first, which on an IPv6-only carrier goes through the carrier's translation. There, a source behind Cloudflare sent the app to a bare IPv4 server that read at about 1 Mbps, while Product X, on IPv6, stayed on Cloudflare and read at full speed. If IPv6 does not connect, the app falls back to IPv4. Wi-Fi is not changed. Please check a film on mobile data: Stats for Nerds → Connected to should show an IPv6 address on port 80, and the speed should reach the film's bitrate.

## Version: 0.10.20261203222212-beta

- (Phone) **Beta: mpv test screen:** a second app icon, "mpv test", plays the last film or episode that the player opened with mpv, and shows mpv's download speed, buffer and position every second. It is a test for the mobile data problem: it shows whether mpv reads a provider stream fast on mobile data when the built-in player does not. Play the film in Fijerena first, then open "mpv test". It is not a feature and has no controls.

## Version: 0.10.20261203160204-beta

- (TV, Phone) **Beta: stream test in Device Info:** for an Admin with Nerd on, Test internet speed (Settings → This Device → Device Info) now also downloads the last film or episode that the player opened, four ways, for 8 seconds each: the player's own request, a plain OkHttp request, Android's HTTP client, and a bare socket. It shows each speed, the time to the first byte and the amount downloaded, but not the address or the login. It tests the mobile data problem: the way that is fast shows where the slowness is. Play the film first, then run the test.
- (TV, Phone) **Beta change removed:** the beta (version 0.10.20261203140435) that followed a redirect over HTTPS is gone. A film or an episode from a source set up with "https://" did not start, because the redirect target does not serve HTTPS. Sources set up with "http://" were not affected.

## Version: 0.10.20261203140435

- (TV, Phone) **Beta: streams stay on HTTPS across a redirect:** when a source is set up with "https://" and its server redirects a film or an episode to a host name on plain HTTP (port 80), the app now follows the redirect over HTTPS (port 443). If that fails, the host stays on HTTP for 10 minutes. On mobile data, a stream over plain HTTP came in at a flat 1 to 1.4 Mbps, while an HTTPS stream (Jellyfin) came in at full speed. A source set up with "http://" and a redirect to an IP address do not change. This is a test for the mobile data problem: for an Admin, the Connected to line in Stats for Nerds shows the port that the stream uses.

## Version: 0.10.20261203124033

- (TV, Phone) **Stream address in Stats for Nerds:** for an Admin, the URL line shows the address of the stream as Product X does, with the user name and the password hidden ("•••"), for example "http://host.example/movie/•••/•••/12345.mp4", and a new Connected to line shows the address the player really connects to after the redirects, for example "203.0.113.7:80 · IPv4", or an IPv6 address in brackets. Other profiles still see the end of the address.

## Version: 0.10.20261203052533

- (TV, Phone) **Films, episodes and live channels on IPv6-only mobile data:** when a source sends a stream to a bare IPv4 address (as Xtream panels do), the app now connects to it through the mobile network's own IPv6-to-IPv4 translation (NAT64), as mpv does, and to the IPv4 address only if that fails. Before, the phone translated each packet itself (CLAT): on an IPv6-only mobile carrier a film came in at a flat 1.1 to 1.4 Mbps in the app and in Product X's ExoPlayer, while Product X's mpv played the same file at full speed. Host names (Jellyfin), Wi-Fi and Ethernet do not change.

## Version: 0.10.20261203045758

- (TV, Phone) **Jellyfin resume point kept after Back:** leaving a Jellyfin film or episode with Back no longer clears its resume point on the server. Back saved the position, and then leaving the player screen sent the server a second stop at 0:00, after the player was gone; the server took it and removed the title from Continue Watching on every device, and its details showed Play with no resume. A stop with no position and no duration now goes to no source.

## Version: 0.10.20261203043054

- (TV, Phone) **Films and episodes on mobile data:** a film or an episode now asks for its file with the same request as Product X, header for header and in the same order: Product X's User-Agent ("VLC/3.0.20 LibVLC/3.0.20", unless you set your own in Settings → This Device), an Accept header for any type, the byte range, "Connection: close" on a new connection, and no "Accept-Encoding" header. On mobile data an Xtream episode came in at a flat 1.1 to 1.4 Mbps, under its bitrate, while Product X played the same file from the same server on the same phone at full speed. The two requests were captured side by side from both apps on a test phone. Live channels, catch-up and HLS streams do not change.

## Version: 0.10.20261203025325

- (Phone) **Empty guide on mobile data:** a guide that has no programmes yet now downloads also on mobile data. After the smaller guide update (version 0.10.20261202222324), the guide downloaded again only on Wi-Fi, so on a phone on mobile data the TV Guide, now and next and Search the guide stayed empty for up to a day. A guide that has programmes still refreshes only on Wi-Fi or Ethernet.

## Version: 0.10.20261203000538

- (TV, Phone) **Films on slow or bursty connections:** a film now asks the server for the file from its first byte as a byte range ("Range: bytes=0-"), as mpv, VLC and other players do. The server then sends the film as it does after a seek. On a phone on mobile data, a film from an Xtream source came in at a flat 1.4 Mbps, too slow for the film, while another player played the same film on the same phone. Live channels, catch-up and HLS streams do not change.
- (TV, Phone) **Duration in Stats for Nerds:** the Duration line shows the length of a film also while the film buffers. Before, it showed "Live" each time the film buffered.
- (TV, Phone) **Speed test shows the connection:** the result of Test internet speed (Settings → About → Device Info) now says the connection that the test ran on, for example "Download: 177.3 Mbps on mobile data, enough for 4K." It names Wi-Fi, mobile data, Ethernet, VPN, Bluetooth or another connection, as on the Connection row when the test started.

## Version: 0.10.20261202232433

- (TV, Phone) **Watched on every copy:** a film or an episode that you watched on one of your Xtream sources now also shows as watched on the copies of your other Xtream sources. A film matches by its TMDB id; an episode by the show's TMDB id, season and episode number. A show's progress bar in TV Shows, Up next in Continue Watching and the New Episodes row follow the same rule, so a show half watched on one source also shows half watched on the other. Only the watched check goes across, not the resume point. Mark unwatched (a film, an episode, a season or a show) on any copy clears the watched check on all copies. Sources that the profile does not have, and Jellyfin sources, are not part of it.

## Version: 0.10.20261202222324

- (TV, Phone) **Smaller guide:** the TV guide takes about half the space on the device. Each programme title and description is now stored once for each guide source, not once for each airing, and the search index has each text once. On a test TV guide with two sources (487,000 programmes) the guide went from 238 MB to 129 MB. The same channels, days and search results stay, descriptions included. After the update the guide downloads again one time, at once: until that refresh ends (some minutes on a TV), the programmes from your guide sources are missing in the TV Guide, in now and next and in Search the guide.
- (TV, Phone) **Jellyfin in Continue Watching:** the Jellyfin films and shows that you are watching no longer go missing from the Continue Watching row on Home when the Jellyfin server is slow to answer. Home now shows the cards that the server gave last time at once, and changes them when the server answers, however long it takes. When the server is down, the row keeps the last cards. A title that you finish or mark as watched goes from the row.

## Version: 0.10.20261202213628

- (TV, Phone) **Jellyfin audio and subtitles on all your devices:** when you choose an audio or subtitle track for a Jellyfin film or episode, live sync now sends the choice to the other devices of your sync group. Play the title on another device and it starts with the same tracks. The choice still does not go to the Jellyfin server.
- (TV, Phone) **Danger Zone:** Admin → This Device now ends with a Danger Zone, with the actions that change the whole device. Each one asks first.
- (TV, Phone) **Restart App:** a new Danger Zone row closes the app and opens it again on its start screen. When something plays, the question says that playback stops. The app writes watch progress, favourites and settings first, so nothing is lost.
- (TV, Phone) **Clear Image Cache moved:** Clear Image Cache is now in the Danger Zone, behind the admin PIN. Device Info still shows the size of the image cache.
- (TV, Phone) **Clear Guide Data and Clear Catalogue:** two new Danger Zone rows. Clear Guide Data removes the programmes of every guide source; the guide downloads again at its next refresh. Clear Catalogue removes the downloaded catalogue of every source; each source downloads it again at its next sync. Favourites and watch history stay.
- (TV, Phone) **Leave Sync Group:** while the device is in a sync group, the Danger Zone also has Leave Sync Group, the same as in Live Sync.
- (TV, Phone) **Reset Settings:** a new Danger Zone row puts the settings of this device back to their defaults and restarts the app. Sources, profiles, PINs, history, favourites and the settings that the sync group shares stay, so the other devices do not change.
- (TV, Phone) **Reset App:** a new Danger Zone row deletes everything on this device and starts the app as a new install. It offers a backup first, then asks the PIN (or asks a second time when there is no PIN). A device in a sync group leaves the group first; when the sync server cannot be reached, the app asks whether to reset anyway.

## Version: 0.10.20261202200829

- (TV, Phone) **Less storage:** the library of your sources takes about 15% less space on the device. Each source's common start of poster and logo addresses is now stored once, and two database indexes that other indexes made unnecessary are gone. On a test TV with four sources (727,000 films, channels and shows) the library went from 327 MB to 277 MB. The space comes back after the next update of each source, in the background.

## Version: 0.10.20261202181105

- (TV) **Home backdrop:** when a card on Home gets new art while it has focus, for example when a row loads again as you come back to Home, the backdrop now changes to the new art. Before, it kept the old art until you moved focus.
- (TV, Phone) **Jellyfin remembers your audio and subtitles:** when you choose an audio or subtitle track for a Jellyfin film or episode, the app now uses it again when you play that title again. A new episode with no choice of its own takes the last choice for its show. The choice stays on this device.
- (TV, Phone) **Mark Jellyfin titles as watched:** you can now mark a Jellyfin film, episode, season or show as watched or unwatched. The mark goes to the Jellyfin server, and the app shows what the server then has. When the server refuses the mark or does not answer, a message says so and nothing changes. Jellyfin clears the resume point of a title that you mark.
- (TV, Phone) **Jellyfin in Continue Watching:** the Continue Watching row on Home now also shows the Jellyfin films and shows that you are watching, from the server, in the order you played them, with one card for each show. When the server is slow, Home shows the row without them after at most 5 seconds.
- (TV, Phone) **Jellyfin progress in the lists:** Jellyfin films, episodes and shows in Films, TV Shows and Recent now show their progress bar or watched check from the Jellyfin server. A show's bar shows how much of the show you watched. When the server is slow or does not answer, the list shows at once, without these bars.
- (TV, Phone) **Jellyfin shows in TV Shows Recent:** a Jellyfin show that you are watching now shows in TV Shows Recent, also with only one episode in progress. It shows one row for each show, in the order you played them, and the row opens the show page.

## Version: 0.10.20261202163353

- (TV, Phone) **Jellyfin resume points:** a Jellyfin film or episode that you watched before and start again now shows "Resume from …" and continues where you stopped. Before, a title marked as played on the server always started from the beginning. In Recent and Favourites, Jellyfin titles now show the Jellyfin source badge and open from the Jellyfin source, not from another source of the list.
- (TV) **Clock on by default:** a TV shows the clock at the top right until you turn off Show Clock in Settings → This Device. A phone keeps it off by default.
- (TV, Phone) **Share What's Playing on for new group members:** a device that joins a sync group now shares what it plays with the group. You can turn this off in the live sync settings.

## Version: 0.10.20261202151659

- (TV, Phone) **Frosted glass:** on phones with Android 12 or later, the bottom bar, sheets and dialogs now frost the list that scrolls under them. On TV and on phones with Android 9 to 11, glass panels show a blurred view of the poster behind them; the poster is blurred once when it changes, so the glass costs no extra work while you browse. On TV, the open side menu and the text under each card on Home are frosted glass, and so is the info panel on film, show and episode pages.

## Version: 0.10.20261202134530

- (TV, Phone) **Quick Connect on every device:** a Jellyfin source signed in with Quick Connect now works on every device of your live sync group, because its session syncs with the source (encrypted). When Jellyfin signs that session out, each device asks an admin to sign in again with Quick Connect in Edit Source.
- (TV, Phone) **Jellyfin in the merged lists:** a Jellyfin source's films and shows now show in Films, TV Shows, Search, Recent, Favourites and the Home rows next to your other sources, each with its source badge. The Browse entry for a Jellyfin source is gone.
- (TV, Phone) **Jellyfin library on the device:** a Jellyfin source now copies its films, shows and episodes to the device when you add it and at each scheduled update, also a source added with Quick Connect. Your Sources and the Home status line show its progress and its last update.

## Version: 0.10.20261202035210

- (TV, Phone) **Accent colours:** each profile can pick an accent colour in its Look rows: Theme Default or one of 8 colours. The colour replaces the theme's accent on main buttons, switches, focus marks and the clock.
- (TV, Phone) **Streams refused on every login:** when the provider refuses a stream with HTTP 403 or 405 on every login of a source (or on its one login), playback now stops at once with a clear message and Retry, and no longer tries the same login again and again.
- (TV, Phone) **The TV guide stays filled while the app is open:** when a guide runs out in less than 12 hours, or its automatic refresh did not run on time, the app refreshes it in the background while you use it, on Wi-Fi or another network that is not metered.
- (Phone) **Settings lists open at your choice:** a Settings list such as Theme or Accent Colour opens scrolled to the option that is saved.

## Version: 0.10.20261202025129

- (TV, Phone) **Plain app name:** the app's name shows as Fijerena, without the trademark sign.

## Version: 0.9.20261201231026

- (TV, Phone) **Refused streams with shared logins:** when the provider refuses a stream and gives no status for the other logins, the app tries another login, and the message no longer says that all logins are in use on other devices.
- (TV, Phone) **Streams refused with HTTP 403 or 405:** on a source with more than one login, the app now tries the stream once on another login.

## Version: 0.9.20261201213600

- (TV, Phone) **Search in Settings goes to the setting:** when you select a result, Settings opens its page at that setting, not at the top. On TV the setting has focus; on the phone the page scrolls to it.
- (TV) **Right from the side menu goes back to Sports:** after you follow your first team, Right from the side menu moves to the Sports page again.

## Version: 0.9.20261201164150

- (TV, Phone) **Time left on live channels:** channel rows show a thin bar for the part of the programme that has played, and the time left, such as "4m left". The bar and the minutes update each minute.
- (TV, Phone) **Source sizes in Settings:** Settings → Sources shows how many channels, films and shows each Xtream source has. Counts in the lists now group their digits, such as "3,006 channels".
- (TV, Phone) **Search in Settings:** type a setting's name in the search field at the top of Settings to find it. Accents and capitals do not matter, and Admin pages still ask for the PIN.
- (TV) **The TV app runs on Android 9 and 10:** TV boxes on Android 9 or 10 and Fire TV devices on Fire OS 7 can now install it, but these devices are not tested. TV and phone now both need Android 9 or later.
- (TV, Phone) **A larger clock with the date:** with Show Clock on, the clock is larger, in the theme's accent colour, and shows the date under it, such as "Tue 1 Dec".
- (TV) **Remote key hints on TV:** the main TV screens show the remote keys that do something there, such as "[OK] Watch" and "[Hold OK] Options". The hints hide while an Undo or a message shows.

## Version: 0.9.20261201150042

- (Phone) **The phone app runs on Android 9 and 10:** phones such as the Sony Xperia XZ1 Compact and XZ2 can now install it. On these versions, Diagnostics cannot show why the app last closed.

## Version: 0.9.20261201122609

- (TV, Phone) **Same database engine on every device:** the app now uses its own copy of SQLite, not the one in Android. Your data stays as it is, and nothing changes on screen.

## Version: 0.9.20261201052148

- (TV, Phone) **No more stuck Settings after joining live sync:** on a new install, joining a sync group or restoring a backup left the app on Settings, and Back did nothing. Now the app leaves Settings when the household's sources arrive and asks who is watching.

## Version: 0.9.20261201033641

- (TV, Phone) **One buffer line in Stats for Nerds:** "Buffer" and "Buffered" are now one line, such as "41s (to 1:00)".
- (TV, Phone) **Go back 30 minutes:** on a live channel with an archive but no guide, the player shows "Go back 30 minutes" in place of "Start over". "Watch live" takes you back to the live channel.

## Version: 0.9.20261201020712

- (TV, Phone) **Fewer catalogue downloads:** after a catalogue sync, opening a category uses the stored list until it is due for a refresh.
- (TV, Phone) **Clearer names in Stats for Nerds:** "Speed" is now "Receiving" and "Bandwidth" is now "Link Speed".
- (TV, Phone) **A catalogue update survives a list that the server cuts off:** when a server stops sending a long list part of the way, the app keeps what it received and gets the rest one category at a time. Before, the update failed.

## Version: 0.9.20261201000201

- (TV, Phone) **DNS over HTTPS:** in Settings → This Device → DNS over HTTPS, you can let the app look up server addresses through Cloudflare, Google, Quad9 or your own server. This can get past an internet provider that blocks IPTV servers through its DNS; it is off by default and set for each device.
- (TV, Phone) **The guide matches channels more accurately:** the guide now reads channel names in all alphabets, and accents no longer stop a match. A channel no longer gets the guide of a channel with a similar name, such as "Sky Sports 1" and "Sky Sports 10".

## Version: 0.9.20261130223655

- (TV, Phone) **One broken entry no longer loses a whole guide:** the app now reads past small errors in a guide file and skips only the entry it cannot read.
- (TV, Phone) **Catch-up works on more providers:** when a provider refuses a catch-up programme, the app tries a second address form before it says the programme is not available.

## Version: 0.9.20261130213802

- (TV, Phone) **Stats for Nerds shows the decoders:** each codec now shows its decoder and whether it is hardware or software. A software video decoder can explain dropped frames on a small box.

## Version: 0.9.20261130211551

- (TV, Phone) **The guide takes much less space:** old programmes no longer stay in the guide's search index, so the guide no longer grows with each refresh. The first refresh gives the space back in small steps and waits while something plays.

## Version: 0.9.20261130193853

- (TV, Phone) **Stats for Nerds is correct on a slow stream:** Speed now shows what arrives now, and the video bitrate shows "Unknown" when the stream does not give it. A retry of the same stream keeps "Keeping up: No" and the slow-connection banner.

## Version: 0.9.20261130183851

- (TV, Phone) **Internet speed test:** Settings → About → Device Info has a speed test on the Connection row. It tells you the speed and if it is enough for 4K, HD or SD, and uses up to 200 MB (50 MB on mobile data).
- (TV, Phone) **Stats for Nerds says whether the connection keeps up:** a new "Keeping up" line shows No while playback rebuffers because the connection is too slow.

## Version: 0.9.20261130160200

- (TV) **Stats for Nerds scrolls on an HD screen:** Up and Down scroll the stats panel, and the arrow keys and OK no longer change channel or seek while it shows. Press OK twice or Back to close it.

## Version: 0.9.20261130005010

- (Phone) **Live Sync device list uses the full width:** each device's name, status and what it plays go across the panel, with its buttons on a line under them.

## Version: 0.9.20261129200408

- (TV, Phone) **Faster start:** the apps now tell Android which code runs at start-up and on Home, so Android can prepare it while the device is idle. The pause after you pick a profile is much shorter.

## Version: 0.9.20261129163816

- (TV, Phone) **Home loads faster:** Home now does less work to show Upcoming Games and what is on now. It fills these rows after its other rows are on screen, so they can show a moment later.

## Version: 0.9.20261129060056

- (TV, Phone) **Upcoming Games and Search the guide find channels much faster:** the app now keeps a small index of channel names on the device, so Home stutters less while it loads. The first time after the update, the app builds the index in the background.

## Version: 0.9.20261129042145

- (TV, Phone) **Less waiting on a source that is down:** when a server does not answer, the app waits longer each time before it tries again, up to 5 minutes. Retry and Refresh still try at once.
- (TV, Phone) **Smoother start with large sources:** the app reads less channel data to find your teams' games, so Home stutters less while it loads.

## Version: 0.9.20261129014231

- (TV, Phone) **Lists catch up when you come back to them:** when you change a film on its page and go back, the list now shows the change at once.
- (TV, Phone) **Jellyfin favourites in lists and search:** the star on a Jellyfin film or show in a list or in search now shows and changes the favourite on the Jellyfin server.

## Version: 0.9.20261128224030

- (TV, Phone) **Smaller and lighter app:** the TV app download is now about 23 MB (was about 96 MB), the phone app is about 26 MB, and the app uses less memory.
- (TV, Phone) **Jellyfin favourites from a film or show page now save on the server:** the star on the page adds and removes the favourite on the Jellyfin server, so other devices and the source's Favourites list show it.

## Version: 0.9.20261128174135

- (TV) **AV1 first on Sony Bravia TVs:** a Bravia with an AV1 decoder now plays the AV1 version of a stream when one is available. AV1 gives the same picture with less data.

## Version: 0.9.20261128164407

- (TV) **The right picture size on more TV boxes:** the app now asks the device if it can decode 4K, and does not guess from the brand. More boxes get 4K, and a Chromecast HD no longer gets a 4K stream it cannot play.

## Version: 0.9.20261128021104

- (TV) **Search is below Home on the TV side menu:** the order is now your profile, Home, Search, then the sections.

## Version: 0.9.20261127183604

- (TV) **Focused game rows no longer touch their bell:** focused game and team rows grow a little less and stay clear of the bell or Follow icon beside them.

## Version: 0.9.20261127182233

- (TV, Phone) **Teams search shows no games:** Teams search shows the team with Follow and its bell; open the team to see its games.

## Version: 0.9.20261127170727

- (TV, Phone) **A game looks for its channels again when you open it:** a game that said "Not found on your channels" can now find them when you open it, without a restart.
- (TV) **Refresh in Sports on TV:** the Sports section and each team and league page have a Refresh icon that reloads the games and their channels.

## Version: 0.9.20261127165050

- (TV, Phone) **More games find their channels:** the app now reads network names with small raised letters (such as ᴿᴬᵂ), spaces inside the name, or the "AT&T:" prefix.

## Version: 0.9.20261127111327

- (TV) **Search is higher on the TV side menu:** Search is now under your profile and above Home. The Browse entries come after the sections.
- (TV, Phone) **Home rows no longer jump on start:** grey card shapes show while Home loads, then all the rows come in together. When you go back to Home, the rows show at once.
- (TV, Phone) **Upcoming Games shows sooner:** the app keeps the last Upcoming Games row, so it shows at once at start and then updates.

## Version: 0.9.20261124054039

- (TV, Phone) **No sync error when the TV wakes the box:** sync now waits for the network to open after the box wakes, so it no longer fails once with "Unable to resolve host".

## Version: 0.9.20261123043127

- (TV) **The catalogue refreshes again while the TV sleeps:** on a TV box, the catalogue refresh no longer fails with "Unable to resolve host" while the TV is off.

## Version: 0.9.20261122013906

- (TV, Phone) **Logs for a black Live TV preview:** the device logs now record more about the video view, to find the cause of a preview that played sound with no picture. Nothing changes on screen.

## Version: 0.9.20261121054144

- (TV, Phone) **A live channel no longer starts after you leave it:** a channel that you leave before its picture comes, or that you change, now stays closed.
- (TV, Phone) **Episode summaries are back:** a show you follow no longer loses its episode summaries after the check for new episodes. A show that lost them gets them again when you open it.

## Version: 0.9.20261120213446

- (TV, Phone) **Live TV on mobile data stays on HLS after a refusal:** when a server refuses one channel as HLS, the source changes to TS only if that channel then plays as TS.

## Version: 0.9.20261120170431

- (TV, Phone) **Up Next plays on again, but not all night:** the next episode plays again when nobody answers the Up Next card. After 4 episodes in a row with no key press or touch, the player stops and goes back to the episode list.

## Version: 0.9.20261120050157

- (TV, Phone) **Live TV on mobile data:** Stream Output Format in Edit Source → Advanced has a new choice, **Auto**, and all Xtream sources now use it. On mobile data a channel plays as HLS when the server allows it, and on Wi-Fi it stays MPEG-TS.
- (TV, Phone) **Live TV recovers by itself:** when a live channel's connection drops, the app starts it again from the live point with a short pause and no error. A good stream no longer reconnects again and again on mobile data.

## Version: 0.9.20261120023124

- (TV, Phone) **Quieter devices list:** Live Sync's devices list no longer shows crash and error counts. A device's Logs action still shows them.

## Version: 0.9.20261120020924

- (TV, Phone) **Live scores for followed teams:** a game that is on now shows its score for all the sports you follow, not only the time left. At the end of a period the time says, for example, "End of 2nd".

## Version: 0.9.20261120012516

- (TV) **The clock stays clear on more TV pages:** on Sports, team and league pages, Reminders and a person's appearances, the title stays at the top and the page scrolls under it.
- (TV) **Sports focus:** Back from a team's page puts focus on that team's logo. A team page opens on its next game.

## Version: 0.9.20261120003010

- (TV) **TV focus you can always see:** a disabled button with focus now shows a ring in the focus colour. On Live Sync, Device Logs, Diagnostics and Device Info, the title stays at the top and the page scrolls under it.
- (TV, Phone) **Text fields keep what you typed:** on TV, a text field keeps its text when focus leaves it, not only on Enter. On the phone, a dialog with a text field moves above the keyboard.
- (TV, Phone) **Move live sync to another server:** Settings → Sync & Backup → Live Sync has **Move to another server**, which copies the group's data to a new server and switches to it; the other devices follow the next time they open. When all devices have moved, **Purge old server** deletes the data from the old server.

## Version: 0.9.20261119181925

- (TV) **Calmer TV buttons:** a button without focus no longer has a coloured fill, so the focused button is the only strong colour on the screen. Delete keeps a red label. The phone is unchanged.

## Version: 0.9.20261119171145

- (TV, Phone) **Less work in the background:** more parts of the app stop their work while the app is hidden and catch up when it comes back.

## Version: 0.9.20261118035523

- (TV, Phone) **Fijerena™ only where the name is the brand:** the trademark sign stays on the About title, the version line and the TV's brand title only.

## Version: 0.9.20261118032216

- (Phone) **GitHub badge in About:** on the phone, the GitHub badge now shows its QR code and link, as the Obtainium badges do.

## Version: 0.9.20261118022450

- (TV, Phone) **Custom User-Agent:** for an admin who is a Nerd, Settings → This Device has Use Default User-Agent. Turn it off to send your own User-Agent on all the device's connections.
- (TV, Phone) **The app's own User-Agent:** all connections now send `Fijerena/<version> (Android)`. If a provider refuses it, a Nerd can set a different one in This Device.
- (TV, Phone) **Fijerena™:** the app's name shows with the trademark sign in English, French and Malagasy.
- (TV, Phone) **Privacy policy and live sync:** the privacy policy now says that live sync needs a sync server that you set up yourself. The Fijerena project runs no sync server, and sync data is encrypted end to end.

## Version: 0.9.20261118004847

- (TV, Phone) **Get the App in About:** Settings → About → About Fijerena has "Get it on" badges for Obtainium and GitHub, with QR codes for a phone to scan. Latest Release moved there from Links.
- (Docs) **Easier to read docs:** the README is now for users, with download buttons, and a new User Guide shows how to use the apps. Privacy and Terms of Use start with a short summary in plain words.

## Version: 0.9.20261117194826

- (TV, Phone) **Results that come at once:** a football team's Last 30 Days shows a game as soon as it ends. Before, a result could be missing for up to a day.

## Version: 0.9.20261117170534

- (TV, Phone) **Sports pages stay up to date:** Sports, team and league pages reload their games while they are open, and every 2 minutes while a game is on. A game that has ended no longer stays in the list.
- (Phone) **Pull to refresh in Sports:** on the phone, pull a Sports, team or league page down to reload the games and their channels.

## Version: 0.9.20261116200546

- (TV, Phone) **Refused Jellyfin password:** when a Jellyfin server refuses the saved password, a pop-up says so. An Admin can open Edit Source to type the new password, and live sync gives it to the other devices; anyone else is told to ask an admin.
- (TV, Phone) **Password check in Add Source and Edit Source:** each check of a Jellyfin login now signs in with the password you typed, so a wrong password is no longer saved.
- (TV, Phone) **New password after an error:** after you save a new password in Edit Source, Retry on a failed screen uses it.

## Version: 0.9.20261113211629

- (TV, Phone) **Games not found on a slow device:** on a slow device, the first sports page no longer says "Not found on your channels" for all games. The rows show that they are still looking.

## Version: 0.9.20261113190650

- (TV, Phone) **Team page opens on the next game:** a team's results are now above its coming games, and the page opens on the next game.
- (TV, Phone) **Games in progress show the score:** a game that is on shows its score and where it is, such as "66'" or "HT", in place of its start time.

## Version: 0.9.20261113182628

- (TV, Phone) **Team results:** a team's page in Sports shows its results of the last 30 days, with the score, the competition and the day.
- (TV, Phone) **Day heading over a league's teams:** the last day's heading no longer stays pinned over a league's teams or a team's results.

## Version: 0.9.20261113170116

- (TV, Phone) **Guide sources on or off for each device:** with Live Sync, turning a guide source on or off no longer changes it on the other devices. Labels, time offsets and refresh intervals still sync; update all devices.

## Version: 0.9.20261113021022

- (Phone) **Device Info on the phone:** the image cache row now lines up with the other rows.
- (TV) **Text stays inside tall rows (TV):** in a Look with round buttons, rows with several lines no longer cut off the start of their text.
- (TV) **Guide source cards in Malagasy (TV):** long labels on Guide Sources cards no longer show one letter per line.
- (TV) **Safe mode buttons on one line (TV):** the four Safe mode buttons are now centred on one line.
- (TV) **Search: Right from the rail goes to the search field:** Right from the navigation rail goes back to the item you came from, or to the search field. It no longer goes to Clear all.
- (TV, Phone) **Video after Home and back:** when you press Home during a film and open the app again, the picture comes back at once, not black.
- (TV, Phone) **Stats for Nerds follows the playback of now:** after Home and back, Stats for Nerds always shows the playback on screen.
- (TV, Phone) **Frame rate of any video:** when a video gives no frame rate, Stats for Nerds shows the measured rate, such as "10.0 fps (measured)", in place of "N/A".

## Version: 0.9.20261112184527

- (TV, Phone) **About shows the commit date:** About Fijerena shows the commit and its date under the version, in place of the build time.
- (TV, Phone) **Complete open-source licences:** Open-Source Licences now lists FFmpeg and the Public Suffix List, and each MIT or BSD library shows its own copyright line.

## Version: 0.9.20261112140702

- (TV) **Clear Image Cache on TV:** the action is now at the end of the image cache row in the Storage card, and its label stays inside the card.

## Version: 0.9.20261112112540

- (TV, Phone) **Storage almost full says what to clear:** when an update stops because the storage is almost full, the message tells you how to free space: remove unused apps, or clear the image cache or the guide data.
- (TV, Phone) **Clear Image Cache:** Settings → About → Device Info has a new action on the image cache row that clears the posters and logos on the device. It asks first.
- (TV, Phone) **A smaller image cache on small devices:** posters and logos now use at most 2% of the device's storage, between 64 MB and 512 MB.
- (TV, Phone) **Safe mode and a full storage:** when the app starts in safe mode and the storage is almost full, the safe mode screen says so and what to clear.
- (TV) **Match Frame Rate:** a new switch in Settings → This Device, off by default, plays films and live channels at a display mode that matches their frame rate, so the picture does not judder. The screen goes black for a few seconds at the change, and the film waits so that you miss nothing.
- (TV, Phone) **Remote M3U channels behind a web page play as channels:** playlist entries with a ".php" address or options after the stream address now show in Live TV, not as films.
- (TV, Phone) **More M3U playlists load:** playlists without the "#EXTM3U" first line or with a byte-order mark now load.
- (TV, Phone) **Full channel names in M3U playlists:** a channel name with a comma now shows in full. A channel with an empty group goes in Uncategorised.
- (TV, Phone) **Guides without end times:** a guide that gives only start times now shows its programmes; each one ends when the next one starts.
- (TV, Phone) **Compressed guides at any address:** a compressed guide now imports even when its address does not end in ".gz".
- (TV, Phone) **Audio and subtitle languages for each profile:** a profile's page in Settings has Audio Language and Subtitle Language under Playback. Films and episodes start in your languages unless you picked a track for that title, and the setting goes to all the profile's devices.

## Version: 0.9.20261112034854

- (TV, Phone) **A full storage during a guide refresh:** when the storage fills during a guide import, the source says so, the guide stays as it was, and the space comes back at once.
- (TV, Phone) **Updates check for space first:** guide refreshes, catalogue updates and playlist downloads stop at once when the storage is almost full, and your guide and catalogue stay as they are.
- (TV, Phone) **More Xtream sources read in full:** one empty or unusual field from a source no longer loses a whole list of channels, films or shows. The app reads what is there and skips only what is missing.
- (Developers) **New CI check:** the build now fails when a test file holds a login, a token, an IP address or a server address.
- (TV, Phone) **Share logs with your sync group:** a new Live Sync switch, on by default, sends the other devices of the group a short summary of this device's recent crashes and errors. Server addresses and logins are hidden.
- (TV, Phone) **Read another device's logs (Nerd):** in Live Sync, a Nerd sees each other device's crash count and can open its log summary. A TV that is hard to reach can now be checked from the phone.
- (TV, Phone) **Send logs from safe mode:** in safe mode, a device in a sync group can send its crash summary once with Send logs to my sync group.
- (TV, Phone) **Logs name the screen:** each new crash or error in Settings → About → Logs says which screen was open.

## Version: 0.9.20261112015711

- (TV, Phone) **A full storage is no longer a "network error":** when the storage fills during an update or download, the app says that the storage is almost full and stops until you free space.
- (TV) **Display mode in Stats for Nerds:** two new rows show the TV's display mode and the refresh rates it offers. The frame rate row now tells 23.976 fps from 24 fps.
- (TV, Phone) **Leaving a film no longer turns its subtitles off:** the app now remembers only the subtitle or audio track that you pick.
- (TV, Phone) **Subtitles Off stays with its title:** turning subtitles off on one title no longer keeps them off on the next one.
- (TV, Phone) **Guides with short times:** guides with times without seconds, or without a space before the time zone, now show correct times.

## Version: 0.9.20261111200651

- (TV, Phone) **Up next waits for you:** the Up next card still offers the next episode, but when nobody answers, the player closes and goes back to the episode list. The card shows at most 4 minutes before the end.

## Version: 0.9.20261111185612

- (TV, Phone) **Guide search counts in your language:** the Nerd line over Search the Guide's results is now in the app language.
- (TV, Phone) **Clearer PIN reminder:** the Set a PIN for Settings reminder now says only that without an admin PIN anyone can change sources, content filters and profiles.
- (TV, Phone) **Jellyfin hears every stop:** the app now always tells the Jellyfin server when playback stops, so the server no longer shows the title as still playing.

## Version: 0.9.20261111170052

- (TV, Phone) **Admin sections straight from Settings:** an admin's Settings now lists the five Admin sections directly, so each opens in one step. The first section you open asks for the admin PIN, once per session.

## Version: 0.9.20261111154728

- (TV, Phone) **About page:** Settings → About → About Fijerena is a new page with the version, the notice that Fijerena provides and hosts no content, the licences, Terms of Use and credits. Its links show a QR code to scan with a phone.
- (Developers) **New CI check:** the build now fails when a class declares a property with a value below an `init` block, which can cause timing crashes.

## Version: 0.9.20261110234723

- (TV) **Episode list no longer shakes, also on episode 2 or 3:** the episode list no longer shakes when the second or third episode has focus.

## Version: 0.9.20261109212252

- (TV) **TV list fixes:** long category names take a second line, episode titles all start in the same place, and focused search chips and section titles show correctly. Channel badges in the TV Guide are no longer cut off.
- (Phone) **Malagasy:** screen readers now read the phone's sheet labels in Malagasy.

## Version: 0.9.20261109201957

- (Phone) **Phone player lists open at your choice:** the Audio, Subtitles and Quality dialogs scroll to the selected row when they open.
- (TV, Phone) **Indigo UI theme:** a new UI theme with an indigo background, a white accent and yellow badges and focus. It comes with a new Look and Feel, **Dial**.
- (TV, Phone) **Night Audio:** a new switch in the player's Audio dialog makes quiet speech louder and loud sounds quieter, for late-night watching. It stays on for the device until you turn it off; while it is on, Atmos and DTS:X objects are not used.
- (TV, Phone) **New episode alerts:** when a source adds an episode or a season of a show you follow, the show gets a **New** badge, and Home gets a **New Episodes** row. Watching the new episodes clears it, also on your other devices; Xtream sources only.
- (TV, Phone) **Send to TV:** on the phone, you can send a film, an episode or a channel to a TV of your sync group that has the app open, at the phone's position. The TV asks first and does not stop what it plays until someone presses Play.

## Version: 0.9.20261107205303

- (TV) **Episode list no longer shakes:** the episode list no longer shakes when one episode has focus.

## Version: 0.9.20261107045753

- (TV, Phone) **Less memory on small devices:** the app keeps less in memory, so a small device no longer freezes during a catalogue refresh after hours of use.
- (TV, Phone) **Live Sync log shows where a slow pass went:** each sync log line now splits the time between the server, decryption and the database.

## Version: 0.9.20261106191210

- (TV, Phone) **Clear guide data shows its progress:** while a guide source's data is cleared, its card shows a progress bar. The clear continues when you leave the page.

## Version: 0.9.20261106183140

- (TV, Phone) **Clear a guide source's data:** the card of a guide source has **Clear guide data**, which deletes its data and frees the space on this device. Deleting a guide source now also frees its space at once.

## Version: 0.9.20261106152527

- (TV) **Stats for Nerds for everyone on TV:** the Stats button in the TV player now shows for all profiles, not only for a Nerd. On live TV without the channel panel, the controls open on Stats.

## Version: 0.9.20261106144615

- (TV, Phone) **Kids' charts on a child's Home:** a child profile now has its own Trending and Popular rows with family and animation films and kids' shows. They show only what the child's sources have and the parental controls allow, and need TMDB Charts on.

## Version: 0.9.20261106050948

- (TV, Phone) **Live Sync shows its progress:** a long sync shows a progress bar, such as "Receiving 1,500 of 4,200", so it no longer looks stuck. The page also says if the device is connected and has a **Reconnect now** button.
- (TV, Phone) **See each device's build in Live Sync:** the devices list shows each device's app version, build type and Android version, and marks a device on an older build.

## Version: 0.9.20261106024835

- (TV, Phone) **Tags on favourites:** give a favourite channel, film or show your own tags, such as "News", with Hold OK (TV) or long-press (phone) → **Tags**. Favourites then shows the tags so that you can see only one tag's favourites; tags sync to the profile's devices, but Jellyfin favourites cannot have tags.

## Version: 0.9.20261106004558

- (TV, Phone) **Show Cast and Guest Stars sorted right on long shows:** Show Cast now lists everyone who was in the main cast of any season. Before, regulars of long shows with a changing cast could show under Guest Stars.

## Version: 0.9.20261105234238

- (TV, Phone) **Guide indexing also waits for other apps:** indexing after a guide refresh also waits while another app plays sound.
- (TV, Phone) **Small devices refresh the guide when idle:** on a device with less than 2 GB of memory, the automatic guide refresh runs only when the device is idle. A refresh you start yourself runs at once.

## Version: 0.9.20261105231019

- (TV, Phone) **Guide refreshes no longer slow down playback:** a guide refresh now updates only the refreshed sources in the search index, in small steps, and waits while a video plays. The guide card says "Indexing waits until playback stops".

## Version: 0.9.20261105192357

- (TV, Phone) **Sports: no more games of another sport:** a game's channels no longer include a programme of two other teams from the same cities.

## Version: 0.9.20261105190742

- (TV) **Show Key Input: old keys go:** each key leaves the list after 30 seconds, so the list shows only recent presses.

## Version: 0.9.20261105183745

- (TV, Phone) **Sports: no more unrelated channels on a game:** a game's channels no longer list every channel that starts with a broadcaster's name.

## Version: 0.9.20261105181242

- (TV) **Show Key Input:** a new switch in Settings → Admin → This Device shows the last 10 remote keys the app received, to find key presses that seem to go missing. It turns itself off after the time you choose.
- (TV, Phone) **Live sync errors name the server:** a live sync failure in Settings → About → Logs now says which sync server it tried.

## Version: 0.9.20261105044735

- (TV, Phone) **Profile avatars show initials:** a profile's avatar shows up to 4 lower-case letters from its name, such as "gu" for "Grown-up". Its shape follows the Look's buttons, and the same avatar shows everywhere.
- (Phone) **Phone: the gear badge no longer hides a letter:** the gear on the profile avatar now sits on its lower corner, clear of the letters.

## Version: 0.9.20261105014113

- (TV, Phone) **No guide refresh or catalogue sync on a full device:** when the storage is almost full, guide refreshes and catalogue syncs do not start. The automatic ones start again when there is space, and a refresh you start tells you why it did not run.

## Version: 0.9.20261104192322

- (TV, Phone) **Guide refresh shows the indexing step:** a guide source's card shows "Indexing…" after its import, so the refresh no longer looks stuck. The card's statistics now include **Indexed in**.
- (TV, Phone) **A waiting card says what it waits for:** a card that waits for its refresh names the guide source in progress: "Waiting for <name> to finish…".

## Version: 0.9.20261104155327

- (TV, Phone) **Guide refresh tells you it is on its way:** a refreshed card shows "Waiting to refresh" until its turn comes. A second Refresh while it waits or runs says "Already refreshing".

## Version: 0.9.20261104141735

- (TV, Phone) **Reminders page:** one page for the profile's game and programme reminders on this device, and for teams with "every game" on. It opens from a bell in Sports and in Search the Guide, and from **Manage reminders** on a reminder.
- (TV, Phone) **Reminder Time:** Settings → Admin → This Device → **Reminder Time** sets how long before the start a reminder rings, from 0 to 60 minutes (10 by default).

## Version: 0.9.20261104104159

- (TV, Phone) **One guide source per URL:** a guide used by several sources is now kept once and downloaded once, and Guide Sources shows one card for it with "Used for: …". The update merges the copies you have; update all linked devices.

## Version: 0.9.20261104035358

- (TV, Phone) **A changed guide offset applies at once:** a new offset in Edit Guide Source moves the programme times at once, without a download, also on your other devices.

## Version: 0.9.20261103193047

- (TV, Phone) **Guide refresh works on mobile data:** on mobile data, Guide Sources now asks "Use Mobile Data?" before a refresh. Before, the refresh did nothing.
- (TV, Phone) **Malagasy: "tsy nety" for a failure:** Malagasy messages now say "tsy nety" for a failure, as the sync status does.

## Version: 0.9.20261103162615

- (Phone) **Sharing the logs no longer closes the app:** Share in Settings → About → Logs now sends the whole log as a text file, with logins masked.
- (TV, Phone) **Search the logs:** Settings → About → Logs has a search field that shows only the matching entries.
- (TV) **Clear log asks first on TV:** Clear in Settings → About → Logs now asks before it deletes the log.

## Version: 0.9.20261103153139

- (TV) **The reminder banner takes the remote's keys:** when a reminder rings, the remote's keys go to its banner at once, and focus stays where it was under it. When a dialog is open, the banner waits until the dialog closes.
- (TV, Phone) **Sync failures kept apart from the last success:** "Last sync" now shows the last successful sync, and a failure no longer moves it. After a failure, the page also shows its time, its reason and the number of failures since the last success.
- (TV, Phone) **A new profile role, Nerd:** a Nerd sees stats and extra information, such as source badges, stream statistics and raw error text, but cannot manage the app. An admin turns it on for any grown-up, a grown-up for itself, and a child is never a Nerd; in Malagasy the role is "Mahay".
- (TV, Phone) **Admin in sections:** Settings → Admin now lists five sections, Profiles, Parental Controls, This Device, Sources & Guide and Sync & Backup, and each opens its own page. The PIN is still asked once.
- (TV, Phone) **Stats and extra information are for a Nerd:** source badges, ids, stats lines and raw error text now show to a Nerd profile, not to the admin. An admin who wants them turns Nerd on.
- (TV, Phone) **One name for the Admin flag:** each profile keeps its Admin switch, and older backups still restore it. Update all linked devices, because an older version does not get Admin changes.

## Version: 0.9.20261103084257

- (TV, Phone) **The phone walk's findings, on both apps:** a film played from two copies of the same source shows once in Recent, and Recent entries no longer show "No title". Shrink Database now asks first, and audio tracks named after the file show their language, codec and channels.
- (TV, Phone) TV walk fixes on both apps: player text and the TV Guide's programme panel are easier to read, empty pages say what to do, and focus rings and rail highlights are consistent.
- (TV, Phone) Language, number and child profile fixes from the French walks on both apps: after a change of language, all text and dates follow the new language at once, and numbers and sizes are written the language's way. A new Search starts with no old filter, and a profile made a child's starts with no search history.
- (TV, Phone) TV walk C fixes on both apps: profile colours have names in place of "Colour 2", and episode titles no longer repeat their code. The rail's Search now searches everything, with a pill to choose the type.
- (TV, Phone) Phone walk C fixes on both apps: a source's last error now shows in the app language in use. The search filter's Source rows show the source's name with its count.
- (TV) TV walk C2 fixes: in the Live TV lists, the catch-up badge moves to a channel's second line, so the name has the whole first line. A rail pick from Search no longer opens the wrong page.

## Version: 0.9.20261102025243

- (TV) **The final TV walk's findings:** Hold OK or Menu on an episode row opens its action menu, form dialogs open on their first field, and tabs, chips and icons have one look.
- (TV, Phone) **The final phone walk's findings:** long names, cards, tiles and headings now fit and line up, and film, show and episode pages give their actions as icons with the label on a long press. Device Info names builds and source types in the app language.
- (TV, Phone) **The TV walk's findings, on both apps:** clearing recent searches now asks first, Add is an icon on all Settings pages, and headings, badges, tabs, chips and buttons each have one look and one order. Text stays legible on bright artwork.
- (TV, Phone) **The same build for the same job, everywhere:** section headings, bin icons, guide source cards and sheet margins now look the same on TV and phone. Internal codes no longer show to users.
- (TV, Phone) **Undo and messages in one place:** on the phone, removing a favourite from a menu now offers Undo, as on TV. All messages show in one place: above the bottom bar on the phone, and at the bottom of the screen on TV.
- (Phone) **One look for the long-press menu:** a title's or channel's menu shows all actions as rows of the same look, with removals just above Cancel.
- (TV, Phone) **Every menu of actions looks the same, on both apps:** all action menus show a title, one row for each action, removals last in the danger colour, and Cancel. TV menus open on the first safe action.
- (TV, Phone) **One look for choices and switches:** lists where you pick one value show radio buttons, lists of several choices show check boxes, and on/off settings show a switch. On the phone you can tap anywhere on such a row.
- (Phone) **The phone bottom bar is see-through again:** a little of the page shows through it in all themes.

## Version: 0.9.20261101215357

- (TV, Phone) **Each Look and Feel sets the whole look:** dialogs, sheets, top bars, icons, panels, list rows and spacing now come from the Look and Feel, not from each screen.
- (TV, Phone) **Easier to read in every Look and Feel:** sheets, the bottom bar, Search tabs, dialog buttons and the TV rail are easier to read and no longer cut text.
- (TV) **TV dialogs open on their main action:** a dialog with Save and Cancel opens on Save; one with a delete action still opens on Cancel.
- (TV, Phone) **Wishlist question after the end:** a show on your Wishlist asks to be removed only when you watch its last episode. The question shows once for each title and profile.
- (TV, Phone) **One error screen on the phone:** all phone errors now show the same layout with the reason and **Retry**, and they retry by themselves when the network comes back. On TV, the import message uses it too.
- (Phone) **Clear Recent on the phone:** Recent in Live TV, Films and Shows has a Clear Recent button, as on TV. Progress and watched marks stay.
- (TV, Phone) **One way to write dates and times:** days and times read the same on all screens, with Today, Tomorrow or Yesterday, else the date. Malagasy days and months have their Malagasy names everywhere.
- (TV, Phone) **Retry on every error, plain words for everyone:** Search, Search the Guide and the Sources list now have **Retry** and retry by themselves when the network comes back. Errors give a plain reason, and the raw error shows only in dev mode.
- (TV, Phone) **A clearer question before watching:** the question before a game or programme that is not on yet is shorter, with **Watch now** as the main button. Malagasy "kalandrie" is now "alimanaka".
- (TV, Phone) **One word for each thing:** the English app now says "film" and "show" everywhere, so Movies is now **Films**. Each action has one name on all screens, and French and Malagasy have the same fixes.

## Version: 0.9.20261101162711

- (TV, Phone) **Watch now or later:** a channel of a game that has not started now asks first: **Watch now**, **Remind Me** or **Add to calendar**. A game that has started opens its channel at once.
- (TV, Phone) **Reminders for guide programmes:** in Search the Guide, a programme that is not on yet offers **Remind Me**. It rings 10 minutes before the start, for the profile in use on that device.
- (TV) **Search the Guide on TV:** the focused channel row is now easy to read.
- (TV, Phone) **Notification channel renamed:** "Game reminders" is now "Reminders", because it also carries guide programmes.

## Version: 0.9.20261101120335

- (TV, Phone) **The day stays on top:** in Sports, league and team pages and Teams search, a day's heading stays at the top while you scroll its games.
- (TV, Phone) **Guide follows a new server address:** when you change an Xtream source's URL, its own guide moves to the new server, and the old guide is removed.

## Version: 0.9.20261101112508

- (TV, Phone) **A better serif for titles:** the Cinema and Calm Look and Feel and the Clay UI theme now use Source Serif 4 for titles.
- (TV, Phone) **Both teams' logos on a game:** a game on the Sports tab and in Teams search shows both teams' logos, home team on top.
- (TV, Phone) **A show's regulars apart from its guest stars:** a show's Cast tab shows the regular cast under **Series Cast**, then the guest stars under **Guest Stars**.

## Version: 0.9.20261101104530

- (TV, Phone) **UI themes in alphabetical order:** the UI Theme picker lists Custom, Standard, then the other themes in alphabetical order.

## Version: 0.9.20261101101306

- (TV, Phone) **Upcoming Games first:** on Home, Upcoming Games now comes before Favourite channels.
- (TV, Phone) **New UI theme Clay:** a warm charcoal background, a terracotta accent and serif titles, with the new Look and Feel **Calm**. Pick it on a profile's page (Look → UI Theme).
- (TV, Phone) **Malagasy:** a channel made for one game is now "Fantsona manokana" on Sports.
- (Phone) **See a theme before you keep it:** on the phone, a tap in a theme or Look and Feel picker shows the option in the picker; **OK** saves it and **Cancel** keeps the old one.
- (Phone) **Dialog buttons stay on screen:** a dialog that opens from the bottom now opens fully, and its list scrolls above the buttons.
- (TV, Phone) **Channel letter fits its frame:** when a channel logo does not load, the first letter in its place now fits small frames.
- (TV, Phone) **Sports channels without their tags:** a game's channels show clean names with badges, as in Live TV. On a game card, "+N" tells how many other channels show the game.
- (TV, Phone) **Full cast count:** the "+N more" cast card counts all the actors not on screen.

## Version: 0.9.20261101054935

- (TV, Phone) **Four streaming-style UI themes:** pick them on a profile's page (Look → UI Theme).
  - **Crimson:** near-black with a red accent and bold titles (new Look and Feel **Bold**).
  - **Forest:** black and dark greys with a bright green accent and pill buttons (new Look and Feel **Groove**).
  - **Aurora:** near-black with a neon green accent, on the Modern Look and Feel.
  - **Royal:** deep navy with a royal blue accent; on TV a focused card grows and glows (new Look and Feel **Spotlight**).
- (TV, Phone) **Forest and Aurora colour themes changed:** they now use the new greens. A profile that used them keeps them with the new colours.

## Version: 0.9.20261101021447

- (TV, Phone) **Sync catches up after an update:** when an update adds a new kind of synced data, the device downloads the sync group's data again once. Only newer changes are applied.
- (TV, Phone) **Full resync:** Settings → Live Sync has a **Full resync** button that downloads all the sync group's data again without leaving the group.

Older versions (before 2026-11-01) are in [RELEASE_NOTES_ARCHIVE.md](docs/user/RELEASE_NOTES_ARCHIVE.md).
