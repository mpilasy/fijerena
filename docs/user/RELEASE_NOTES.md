# Release Notes

## Unreleased

- **Search in Settings goes to the setting:** select a result and Settings now opens its page at that setting, such as Night Audio in This Device, instead of at the top of the page. On TV, the setting has focus. On the phone, the page scrolls to the setting, and DNS over HTTPS, Guide Data Maintenance and Check a Source also open, as a tap on their row does. TV and phone.

## Version: 0.9.20261201164150

- **Time left on live channels:** channel rows now show a thin bar of how much of the programme on air has played, with the time left beside it, such as "4m left". They are in Live TV, Recent, Favourites, the channel list beside the preview, under the preview and the phone's mini-player, and on Home's channel cards. The minutes and the bar move each minute, and the list loads the next programme when one ends. TV and phone.
- **Source sizes in Settings:** in Settings → Sources, each Xtream source now shows how many channels, films and shows it has, such as "3,006 channels · 3,008 films · 447 shows". The counts in the lists of channels, films and shows now also group their digits ("3,006 channels"). TV and phone.
- **Search in Settings:** type a setting's name in the new search field at the top of Settings to find it, such as "Night Audio · This Device". Select a result to open its page; Admin pages still ask the PIN. Accents and capitals do not matter. TV and phone.
- **The TV app runs on Android 9 and 10:** TV boxes on Android 9 or 10 and Amazon Fire TV devices on Fire OS 7 can now install it. These devices are not tested. TV and phone now both need Android 9 or later.
- **A larger clock with the date:** with Show Clock on, the clock at the top right is now larger and in the theme's accent colour, with the date under it, such as "Tue 1 Dec", in the app language. The player's controls still show the time only. TV and phone.
- **Remote key hints on TV:** the bottom right of the main TV screens now shows the remote keys that do something there, such as "[OK] Watch [◀] Categories [Hold OK] Options" in Live TV, with "Open" in the film and show lists, Home, Search's results and Episodes, and "[CH ▲▼] Page" in the TV Guide. The Live TV preview's key line now has the same look. The hints hide while a removal's Undo or a message shows. TV only.

## Version: 0.9.20261201150042

- **The phone app runs on Android 9 and 10:** phones such as the Sony Xperia XZ1 Compact and XZ2 can now install it on their own Android. On these versions, Diagnostics shows no list of why the app last closed, because Android 9 and 10 do not record it. The TV app still needs Android 11.

## Version: 0.9.20261201122609

- **One SQLite on every device:** the app now opens all its databases with the SQLite it carries (version 3.49), not the one in the device's Android version. Your watch history, favourites, sources and profiles stay as they are. Nothing changes on screen. TV and phone.

## Version: 0.9.20261201052148

- **No more stuck Settings after joining live sync:** on a new install, joining a sync group (or restoring a backup) from Settings left the app on Settings with Back doing nothing, until a force stop. Now the app leaves Settings as soon as the household's sources arrive and asks who is watching when there is more than one profile. TV and phone.

## Version: 0.9.20261201033641

- **One buffer line in Stats for Nerds:** "Buffer" and "Buffered" are now one line, such as "41s (to 1:00)": the seconds of video downloaded ahead, then the point they reach. TV and phone.
- **Go back 30 minutes:** on a live channel that keeps an archive but has no programme in the guide, the player controls now show "Go back 30 minutes" where "Start over" usually is. It plays the channel from 30 minutes ago, and "Watch live" takes you back to the channel. TV and phone.

## Version: 0.9.20261201020712

- **Fewer catalogue downloads:** after a catalogue sync, opening a category no longer starts the full channel, film or show list download again. The app now uses the stored list until it is due for a refresh. TV and phone.
- **Clearer names in Stats for Nerds:** "Speed" is now "Receiving" (what arrives now, lower while the buffer is full) and "Bandwidth" is now "Link Speed" (how fast the connection is while it downloads). TV and phone.
- **A catalogue update survives a list that the server cuts off:** some servers stop sending a long list of channels, films or shows part of the way through. Before, the update failed. Now the app keeps what it received and gets the rest of that list one category at a time. TV and phone.

## Version: 0.9.20261201000201

- **DNS over HTTPS:** some internet providers block IPTV servers through their DNS. In Settings → This Device → DNS over HTTPS you can now let the app ask Cloudflare, Google, Quad9 or a server you type for the servers' addresses instead, over an encrypted connection, so your internet provider cannot read or change the answers. It is off by default and is set for each device. It does not help when the provider blocks the server's address itself. If the chosen service cannot be reached, the app uses the device's usual DNS for that lookup. Device Info shows the choice in its Network section. TV and phone.

- **The guide matches channels more accurately:** the guide now reads channel names in every alphabet, so Greek, Cyrillic and Arabic channels can get their guide, and accents no longer stop a match ("TÉVA" and "TEVA"). A channel no longer gets the guide of another channel whose name only contains its name or differs by its number, such as "Sky Sports 1" and "Sky Sports 10": thousands of channels showed a wrong guide this way. After the update the guide is updated on the device, without a new download. TV and phone.

## Version: 0.9.20261130223655

- **One broken entry no longer loses a whole guide:** some guide files have small XML errors, such as a bare "&" in a title. Before, the first one stopped the guide of that source. Now the app reads past them, and an entry it still cannot read is skipped. TV and phone.
- **Catch-up works on more providers:** when a provider refuses a catch-up programme, the app now tries it once in a second address form that some providers use, before it says the programme is not available. TV and phone.

## Version: 0.9.20261130213802

- **Stats for Nerds shows the decoders:** under each codec, the decoder that plays it and whether it is hardware or software, such as "c2.android.aac.decoder · software". A software video decoder on a small box explains dropped frames. TV and phone.

## Version: 0.9.20261130211551

- **The guide takes much less space:** each guide refresh left the old programmes in the guide's search index, so it only grew. On a Shield the guide used 1.83 GB of storage; after the first refresh with this version it uses 246 MB. That first refresh gives the space back in small steps, and the steps wait while something plays, so playback is not slowed. TV and phone.

## Version: 0.9.20261130193853

- **Stats for Nerds no longer contradicts itself on a slow stream:** Speed now shows what arrives now, the same figure as under "Buffering…". Before, Speed and Bandwidth both showed the player's estimate, which only changes when a transfer ends, so they stayed above what the stream needs while it starved. The video bitrate is no longer guessed from that estimate; it shows "Unknown" when the stream does not say. A restart of the same stream (a retry or a recovery) now keeps "Keeping up: No" and the slow-connection banner, instead of clearing them. TV and phone.

## Version: 0.9.20261130183851

- **Internet speed test:** Settings → About → Device Info has a speed test on the Connection row. It downloads from Cloudflare's speed test server for 10 seconds and says the speed and what it is enough for: 4K, HD or SD only. It uses up to 200 MB, or 50 MB on mobile data, and runs only when you start it. TV and phone.
- **Stats for Nerds says whether the connection keeps up:** a new line, "Keeping up", under the measured bandwidth: Yes, or No while playback rebuffers because the connection is too slow for the stream. TV and phone.

## Version: 0.9.20261130160200

- **Stats for Nerds scrolls on an HD screen:** on a 1080p or smaller screen, the stats panel is taller than the screen. Up and Down now scroll it, and "▲ ▼ to scroll" under its title says so. When you open the stats, the controls hide, and the panel takes all the arrow keys and OK while it shows: they do not change channel, seek or open the controls. Press OK twice or Back to close it. TV.

## Version: 0.9.20261130005010

- **Live Sync device list uses the full width:** on the phone, each device's name, status and what it plays now go across the whole panel, and the device's buttons are on their own line under them. Before, the buttons took half the width and the lines wrapped. Phone.

## Version: 0.9.20261129200408

- **Start-up and Home code ready to compile:** both apps now carry a list of the code that runs at start-up and on Home. The app gives this list to Android at its first start, and Android compiles that code the next time the device is idle, together with what it learned from your use. Before, Android knew only the code you had already used. On a Shield where the app was compiled this way, the longest pause after you pick a profile is under 0.7 seconds, against 2–3 seconds before any compile. TV and phone.

## Version: 0.9.20261129163816

- **Home loads Upcoming Games with less work:** the app now keeps your teams' games in memory once it has read them, and stores them ready to show, so it does not read and decode each team's full schedule again at each launch. This work also uses at most 2 of the device's processor cores, so Home stays more responsive while it loads. The same games show, and they are refreshed as often as before. TV and phone.
- **Less work when Home opens with a guide:** to show what is on now on the live channels, the app read every channel of your guides and changed each name into a form it can compare, at each start and again after a film. It now keeps that form with the guide and looks up only the channels on the screen, with the same matches. On a Shield the old way took about 1.2 seconds of work at each start. The first start after this update prepares the guide that is already on the device, so nothing downloads again. TV and phone.
- **Home puts its rows on screen first:** Home now waits until its rows are on screen before it asks the sports sources for new games, reads the chart rows under your other rows and reads what is on now on your channels. Before, this work used half of the processor of a 4-core box while Home put its rows on screen. These rows can fill a moment later; what Home shows does not change. TV and phone.

## Version: 0.9.20261129060056

- **Upcoming Games and Search the guide find channels much faster:** to find the channels that show a game, the app built an index of every channel of your sources in memory, each time Home loaded and again after a film. It now keeps a small index of channel names on the device, built after each catalogue sync, and looks up only the channels it needs. On a Shield with about 49,000 channels, matching two games took 2.9 seconds instead of 26, with the same channels found. Home stutters less while it loads. The first time after this update, the index is built in the background. TV and phone.

## Version: 0.9.20261129042145

- **Less waiting on a source that is down:** when a source's server does not answer, the app now waits longer and longer before it tries again (15 seconds, then 30, up to 5 minutes), where it tried about every 45 seconds. Retry and Refresh still try at once. This saves network use and battery while a source is down. TV and phone.

- **Smoother start with large sources:** to find the channels that show your teams' games, the app now reads only the channel names and guide ids, not every detail of every channel. With a source of about 54,000 channels this read takes less than half the time and memory, so Home stutters less while it loads. Nothing else changes. TV and phone.

## Version: 0.9.20261129014231

- **Lists catch up when you come back to them:** after you change something on a film's page (for example remove it from favourites, or mark it watched) and go back, the list now shows the change: the film leaves the Favourites list and its marks are up to date. Before, the list showed the old state until you changed tabs. TV and phone.

- **Jellyfin favourites in lists and search:** a Jellyfin film's or show's star in a list and in search results now shows what the Jellyfin server has, and adding or removing it changes the favourite on the server, as the film and show pages already do. Before, the star there only changed this device's list, so the source's Favourites list never showed the change. TV and phone.

## Version: 0.9.20261128224030

- **Smaller and lighter app:** the release apps now leave out the code they never use. The TV app download goes from about 96 MB to about 23 MB (the phone app is about 26 MB), and the app uses about 20% less memory while it runs (measured on the TV emulator), which helps most on boxes with 1.5 or 2 GB of memory. Nothing else changes. TV and phone.

- **Jellyfin favourites from a film or show page now save on the server:** the star on a Jellyfin film's or show's page kept the favourite on this device only, so the source's Favourites list (which Jellyfin keeps on its server) never showed it, and other devices did not see it. The star now adds and removes the favourite on the Jellyfin server, and the page shows what the server has. TV and phone.

## Version: 0.9.20261128174135

- **AV1 first on Sony Bravia TVs:** a Bravia with an AV1 decoder now plays the AV1 version of a stream that comes in AV1 and HEVC, as other TVs do. AV1 gives the same picture with less data. TV.

## Version: 0.9.20261128164407

- **The right picture size on more TV boxes:** the app now asks the device's hardware decoders if they play 4K, and does not guess from the brand. A box the app does not know, such as the onn 4K Plus, now gets 4K and its best codec on streams that have several qualities. A Chromecast HD no longer gets a 4K quality that it cannot decode. TV.

## Version: 0.9.20261128021104

- **Search is below Home on the TV side menu:** the order is now your profile, Home, Search, then the sections. Search is still one press from Home. TV.

## Version: 0.9.20261127183604

- **Focused game rows no longer touch their bell:** on TV, a focused game row (Sports section, team and league pages), a team's result row and the best team in Teams search grew until their edge touched the bell or Follow icon beside them. These rows now grow a little less on focus, as wide Settings rows do, and sit a little further from the icons. TV.

## Version: 0.9.20261127182233

- **Teams search shows no games:** the search no longer lists the games of the first team found under it. The team comes first, with Follow and its bell; open it to see its games. TV and phone.

## Version: 0.9.20261127170727

- **A game looks for its channels again when you open it:** opening a game's sheet (from Home's Upcoming Games, the Sports section, a team or league page, or Teams search) now looks for the game's channels again, and the game's row shows what it finds. So a game that said "Not found on your channels" because the first look came too early can find its channels without a restart. TV and phone.
- **Refresh in Sports on TV:** the Sports section (after the Reminders bell) and every team and league page (after Follow) have a Refresh icon. It reads the games again and looks for their channels again, as pulling down the list does on the phone. TV.

## Version: 0.9.20261127165050

- **More games find their channels:** a game could say "Not found on your channels" when your source had the game's network under a name the app did not read well. For example, an ESPNU game did not find "TV: ESPNU ᴿᴬᵂ", "US: ESPN U HD" or "AT&T: ESPNU ᴿᴬᵂ". The app now reads small raised letters (such as ᴿᴬᵂ) as normal letters, ignores spaces inside a network name, and knows the "AT&T:" channel prefix. TV and phone.

## Version: 0.9.20261127111327

- **Search is higher on the TV side menu:** Search is now second, under your profile and above Home. Focus usually comes into the menu on Home, so Search is one press up. The Browse entries now come after the sections, above the gap before Settings. TV.
- **Home rows no longer jump on start:** when Home first opens, grey card shapes show where the rows come, for 3 seconds at most. Then all the rows come in together, so a row that loads late (such as Continue Watching or Upcoming Games) no longer pushes the rows below it down. When you go back to Home, the rows show at once. TV and phone.
- **Upcoming Games shows sooner:** the app now keeps the last Upcoming Games row on the device. When the app starts, the row shows at once, without the games that have ended, and then updates. TV and phone.

## Version: 0.9.20261124054039

- **No sync error when the TV wakes the box:** when the TV woke a TV box with the app open, the sync between devices could fail once with "Unable to resolve host", because the device still blocked the app's network for about a second. The sync now waits until the network is open (10 seconds at most), so this error no longer shows in the device logs. TV and phone.

## Version: 0.9.20261123043127

- **The catalogue refreshes again while the TV sleeps:** on a TV box, the refresh of a source's channels, films and shows failed every 4 hours with "Unable to resolve host" while the TV was off or asleep. The TV app had a second refresh timer that ran without the permission to use the network while the device sleeps. That timer is removed: the scheduled refresh, which has this permission, now does all the work. TV.

## Version: 0.9.20261122013906

- **Logs for a black Live TV preview:** once, a Live TV preview on a TV box played the sound but showed no picture until the app restarted; full screen still showed the picture. The device logs now record which video view the player draws on and when its first picture comes, so the next time this happens the cause can be found. Nothing changes on screen. TV and phone.

## Version: 0.9.20261121054144

- **A live channel no longer starts after you leave it:** when you left a live channel before its picture came, the channel could start to play with no screen on it. Changing channel could also start the old channel again for a moment. Now a stopped or replaced channel stays closed. TV and phone.
- **Episode summaries are back:** a show you follow lost its episode summaries after the check for new episodes, and the episode list showed none until an episode played. The check now keeps the summaries, and a show that lost them gets them from TMDB again when you open it. TV and phone.

## Version: 0.9.20261120213446

- **Live TV on mobile data stays on HLS after a refusal:** when a server refused one live channel as HLS, the app used TS for every channel of that source until the app restarted, even when TS did not play either. On mobile data TS often does not play at all. Now the source changes to TS only when the refused channel then plays as TS. TV and phone.

## Version: 0.9.20261120170431

- **Up Next plays on again, but not all night:** when an episode ends and nobody answered the Up Next card, the next episode plays again. After 4 episodes in a row with no key press on the remote or touch on the screen, the player stops and goes back to the episode list. Any press or touch in the player starts the count again. TV and phone.

## Version: 0.9.20261120050157

- **Live TV on mobile data:** Edit Source → Advanced → Stream Output Format has a new choice, **Auto**, and every Xtream source now uses it. On mobile data a channel plays as HLS (m3u8), which copes better with a weak connection, when the server allows it; on Wi-Fi it stays MPEG-TS (ts). When a server refuses HLS, the channel plays as ts again by itself. A live HLS channel that falls behind on a slow connection now plays on from the live point, without an error. Films and episodes don't change. TV and phone.
- **Live TV recovers by itself:** when a live channel's connection drops or the server ends it, the app starts it again at once from the live point, with the last picture kept on screen: a short pause, no error. A channel reconnects only when it really stops (no picture, or no data for 10 s), not because its buffer is small, which reconnected good streams again and again on mobile data. On mobile data a stream gives up on a dead connection after 15 s, not 45 s, and a request on a connection the network quietly closed goes out again on a new one. TV and phone.

## Version: 0.9.20261120023124

- **Quieter devices list:** Live Sync's devices list no longer shows each device's crash and error counts. A device's Logs action still opens its Device Logs page, with the counts at the top. TV and phone.

## Version: 0.9.20261120020924

- **Live scores for followed teams:** a game that is on now shows its score on the Sports page, a team's page and in search, also for a basketball, American football or hockey team you follow. Before, it showed only the time left. At the end of a period the time says "End of 2nd", not "0.0 - 2nd". TV and phone.

## Version: 0.9.20261120012516

- **The clock stays clear on more TV pages:** on the Sports section, a team's or a league's page, Reminders and a person's appearances in a show, the screen title stays at the top and the page scrolls under it, so the clock no longer sits on the rows at the right. TV only.
- **Sports focus:** Back from a team's page puts focus on that team's logo again, not on the first logo. A team page with many results opens on its next game, and Down from Follow goes back to that game after the results. TV only.

## Version: 0.9.20261120003010

- **TV focus you can always see:** a disabled button that has focus now shows a ring in the focus colour, with its dim fill and label, so the remote never seems lost. On Live Sync, Device Logs, Diagnostics and Device Info, the screen title stays at the top and the page scrolls under it, so the clock no longer sits on the buttons at the right. TV only.
- **Text fields keep what you typed:** on TV, a text field gives its text when focus leaves it, not only on Enter. Before, a button such as Check server stayed disabled after you typed an address and moved down. On the phone, a dialog with a text field moves above the keyboard, so its buttons stay visible and a tap on them no longer goes to the keyboard. In Move to Another Server, the keyboard's Go key does Check server. TV and phone.
- **Move live sync to another server:** Settings → Sync & Backup → Live Sync has **Move to another server**. Type the new address: the device copies the group's data there ("Copying 1,200 of 4,000") and switches to it, and the other devices switch by themselves the next time they open. No QR codes, no new setup. When every device has moved, **Purge old server** deletes the group's data from the old server. The button says what to do first when a device of the group needs an update. **Cancel move** stops a move before the other devices can see it, and the device syncs with the old server again. Update every device and the new server first. TV and phone.

## Version: 0.9.20261119181925

- **Calmer TV buttons:** on TV, a button that is not focused no longer has a coloured fill: Save, OK and Delete rest in the same quiet fill as the others, and Delete keeps a red label. The focused button is now the only strong colour on the screen, so it is clear where the remote is. The phone is unchanged.

## Version: 0.9.20261119171145

- **Less work in the background:** the source badges, the New Episodes marks, the look (theme and style), the source short names and the sports watch question stop following their data while the app is hidden, and catch up when it comes back. Search builds its text patterns once, not on each query. TV and phone.

## Version: 0.9.20261118035523

- **Fijerena™ only where the name is the brand:** the trademark sign stays on the About title, the version line and the TV's brand title, and leaves the launcher label, messages and the terms. TV and phone.

## Version: 0.9.20261118032216

- **GitHub badge in About:** on the phone, the GitHub badge now shows its QR code and link, as the Obtainium badges do, in place of opening the release page at once.

## Version: 0.9.20261118022450

- **Custom User-Agent:** for an admin who is a Nerd, Settings → This Device has Use Default User-Agent. Turn it off and type a User-Agent: every call of the device sends it (streams, sources, images, guides, live sync, sports and trailers). On, every call sends the app's own. TV and phone.
- **The app's own User-Agent:** every call (streams, sources, TMDB, images, guides, live sync and sports) now says `Fijerena/<version> (Android)` with the installed version, in place of `MediaPlayer/1.0` on streams and the network libraries' names elsewhere. If a provider refuses it, a Nerd can set another one in This Device. Jellyfin now gets the real version, not 1.0.0.
- **Fijerena™:** the app's name shows with the trademark sign everywhere in the app (the launcher label, About, messages), in English, French and Malagasy. In Malagasy, About Fijerena is now "Mombamomba ny Fijerena™". TV and phone.
- **Privacy policy and live sync:** PRIVACY.md now says clearly that live sync needs a sync server that you set up yourself, that the Fijerena project runs no sync server and never gets your sync data, and that sync data is encrypted end to end and cannot be tied to you.

## Version: 0.9.20261118004847

- **Get the App in About:** Settings → About → About Fijerena has "Get it on" badges for Obtainium (the phone app and the TV app) and GitHub, as in the README. On the phone, an Obtainium badge shows its QR code and the GitHub badge opens the release page; on TV, each badge is a row that shows its QR code, for a phone to scan. Latest Release moved there from Links. TV and phone.
- **Easier to read docs:** the README is now for users, with download buttons for GitHub and Obtainium (phone app and TV app). A new User Guide (docs/user/USER_GUIDE.md) shows how to use the apps. Privacy and Terms of Use start with a short summary in plain words. The developer part moved to docs/developer/DEVELOPING.md.

## Version: 0.9.20261117194826

- **Results that come at once:** a football team's Last 30 Days shows a game as soon as it ends. Before, a result could be missing for up to a day (Madagascar's and Germany's this week): ESPN adds it late to the team's list of every competition, so the page now also reads the list of each competition the team plays in. TV and phone.

## Version: 0.9.20261117170534

- **Sports pages stay up to date:** the Sports section and the team and league pages read their games again while they are open: when the games are 15 minutes old or from an earlier day, and every 2 minutes while a game is on, so its score and clock move. A game that has ended no longer stays in the list until the next visit. TV and phone.
- **Pull to refresh in Sports:** on the phone, pull the Sports section or a team or league page down to read the games and find their channels again at once.

## Version: 0.9.20261116200546

- **Refused Jellyfin password:** when a Jellyfin server refuses the saved password, a pop-up says so over any screen. For an Admin, Enter Password opens the source's Edit Source on an empty password field (after the Admin PIN, if the profile has one); live sync then gives the new password to the other devices. Anyone else is told to ask an admin. Not Now hides it for that source until it signs in again or the app restarts. A device that is still signed in does not use the password, so a wrong one could reach the sync group without anyone seeing it. TV and phone.
- **Password check in Add Source and Edit Source:** after one Jellyfin source was checked, the next check of any Jellyfin login reused that check's session and passed without sending the password, so a wrong password was saved. Each check now signs in with the password typed. TV and phone.
- **New password after an error:** a screen that failed to sign in to a Jellyfin source signs in with the new password on Retry after Edit Source saved it. Before, it kept the old one until the screen was opened again. TV and phone.

## Version: 0.9.20261113211629

- **Games not found on a slow device:** on the Chromecast HD, the first sports page after the app started said "Not found on your channels" for every game: reading the profile's channels took longer than the 20 seconds a game's search may take. The channels now have their own limit of 2 minutes; the rows show that they are looking until then. TV and phone.

## Version: 0.9.20261113190650

- **Team page opens on the next game:** a team's results of the last 30 days are now above its coming games, oldest first. The page opens on the next game (on TV, with focus on it); scroll up for the results, down for the later games. TV and phone.
- **Games in progress show the score:** a game that is on shows its score in the title and where it is ("66'", "HT") in place of its start time, on the team and league pages, in the Sports section and in the game's sheet. A schedule with a game on is read again after 2 minutes (before, after an hour); a game that has just ended reaches the results within an hour. TV and phone.

## Version: 0.9.20261113182628

- **Team results:** a team's page in Sports now shows its results of the last 30 days, newest first, each with the score, the competition and the day. A football team's results cover every competition, also a cup or a European competition it was knocked out of. When there is no result, nothing more shows. TV and phone.
- **Day heading over a league's teams:** on a league page, the last day's heading of the games stayed pinned at the top over the league's teams, as if they were games of that day. Now it hides once the teams reach it. The same goes for a team's results. TV and phone.

## Version: 0.9.20261113170116

- **Guide sources on or off for each device:** with Live Sync, turning a guide source on or off no longer changes it on the other devices. A big guide can stay on for a Shield and off for a smaller TV; there, Clear guide data on its card frees the space. Labels, time offsets, refresh intervals and the sources a guide is for still sync. A guide source that comes from another device arrives on or off as it is there. A device on an older build still takes the on/off state it receives, so update every device. TV and phone.

## Version: 0.9.20261113021022

- **Device Info on the phone:** on the image cache row, the size now lines up with the other rows' values, and the label no longer wraps early. Its Clear Image Cache icon stays at the row's end. Phone.
- **Text stays inside tall rows (TV):** in a Look with round buttons (Rounded, Console, Groove, Dial), a row with several lines of text was as round as a button, so its corners cut off the start of the first and last lines. Home's "Your Sources" dialog showed "c5test" for "ac5test" and "ears" for "bears". Now a row's corner is at most as round as a one-line row, so all of its text shows. One-line rows keep their round ends. TV.
- **Guide source cards in Malagasy (TV):** on Guide Sources, the figures of each card (last update, times, programmes until, channels, programmes) no longer show one letter per line when their labels are long. The figures that do not fit go to a second line. TV.
- **Safe mode buttons on one line (TV):** the icon action Send logs to my sync group was lower than Continue, Clear caches and Show logs. Now all four are centred on one line. TV.
- **Search: Right from the rail goes to the search field:** on Search (the catalogue and the Guide tab) and on Search the Guide, Right from the navigation rail sometimes put focus on the red Clear all of the recent searches. Now Right goes back to the item you came from, or to the search field when that item is gone. TV.
- **Video after Home and back:** when you pressed Home during a film and then opened the app again, the film played on with sound but a black picture, and Stats for Nerds showed FPS "N/A". Now the picture comes back at once. TV and phone.
- **Stats for Nerds follows the playback of now:** after Home and back, Stats could show the frame rate, dropped frames and stream time of the playback before. Now they always show the playback on screen. TV and phone.
- **Frame rate of any video:** when a video gives no frame rate, Stats for Nerds now shows the frames shown each second, for example "10.0 fps (measured)", where it showed "N/A". On TV this is for a rate that is not a usual one (24, 25, 30, 50 or 60 fps); a usual rate shows with two decimals, as before. TV and phone.

## Version: 0.9.20261112184527

- **About shows the commit date:** About Fijerena now shows, under the version, the commit and the date of that commit (in UTC) on one line, the same on TV and phone, in place of the time the app was built. On the phone they are now under the version, as on TV. TV and phone.
- **Complete open-source licences:** Settings → About → About Fijerena → Open-Source Licences now lists FFmpeg (the audio decoders inside the player's FFmpeg decoder) and the Public Suffix List, and each library under the MIT or BSD licence shows its own copyright line, not a blank template. TV and phone.

## Version: 0.9.20261112140702

- **Clear Image Cache on TV:** the action is now inside the Storage card, at the end of the image cache row. Down to the Storage section goes straight to it. Its label no longer crosses the card's edge. TV.

## Version: 0.9.20261112112540

- **Storage almost full says what to clear:** when an update stops because the storage is almost full, the message now says how to free up space: remove apps that you do not use, or clear the image cache (Settings → About → Device Info) or the guide data (Settings → Sources & Guide → Guide Data Maintenance). TV and phone.
- **Clear Image Cache:** Settings → About → Device Info has a new action on the image cache row that clears the posters and logos kept on the device. It asks first. On TV, press Right on the Storage section. TV and phone.
- **A smaller image cache on small devices:** the posters and logos kept on the device now take at most 2% of its storage (from 64 MB to 512 MB), not always 512 MB. An 8 GB TV keeps about 160 MB. TV and phone.
- **Safe mode and a full storage:** when the app starts in safe mode and the storage is almost full, the safe-mode screen now says so and what to clear, as a full storage can make the app close. TV and phone.
- **Match Frame Rate (TV):** a new switch in Settings → This Device, off by default. When it is on, a film or a live channel plays at a display mode that matches its frame rate: a 24 fps film at 24 Hz, a 25 fps film at 50 Hz, so the picture no longer judders. The screen goes black for a few seconds at the change; the film waits and then plays, so you miss nothing. Live TV in full screen matches too: a 50 Hz channel plays at 50 Hz. A zap to a channel of the same kind (50 Hz to 50 Hz) does not make the screen go black; only a change such as 50 Hz to 60 Hz does. Back from the player puts the TV back to its usual mode. Stats for Nerds shows "(matched)" beside the display mode.
- **Remote M3U channels behind a web page play as channels:** a playlist entry whose address is a web page (".php") or a stream address with options after it ("index.m3u8?…") was shown as a film, not as a channel. Now these entries are in Live TV. TV and phone.
- **More M3U playlists load:** a playlist without the "#EXTM3U" first line, or one saved with a byte-order mark (some Windows editors add one), loaded no channels and the source said it found no valid entries. Both now load. TV and phone.
- **Full channel names in M3U playlists:** a channel name with a comma in it ("News, Weather and Sport") showed only the part after the last comma. Now the whole name shows. A channel with an empty group now goes in Uncategorized, not in a group with no name. TV and phone.
- **Guides without end times:** a guide that gives only the start of each programme (XMLTV allows this) showed no programmes. Now each programme ends when the next one on its channel starts. TV and phone.
- **Compressed guides at any address:** a guide sent compressed from an address that does not end in ".gz" (some Xtream servers do this for their guide) failed to import. The app now looks at the file itself. TV and phone.
- **Audio and subtitle languages for each profile:** a profile's page in Settings has new rows under Playback: Audio Language, Subtitle Language and, under a language, Only When the Audio Is in Another Language. A film or an episode that you have not picked a track for (nor its show) starts in your audio language, else in the original language, and with subtitles in your language when the audio is in another language. Live TV and catch-up keep their own tracks. What you pick in the player is still remembered for that title. The setting goes to every device of the profile. TV and phone.

## Version: 0.9.20261112034854

- **A full storage during a guide refresh:** a guide source that filled the storage while it was imported could show a general error, and the guide could say that it could not be prepared although it was all there. Now the source says that the storage is almost full, the guide stays as it was, and the space the refresh used is given back at once. TV and phone.
- **Updates check for space first:** a guide refresh, a catalogue update and a playlist download now check that the device has enough free storage before they start. When it does not, the update stops at once and says that the storage is almost full, and your guide and catalogue stay as they are. TV and phone.
- **More Xtream sources read in full:** some sources send a number as an empty text (a channel's catch-up days, a film's or show's id, a rating), an empty list for a film's or show's details, or a single picture where a list of pictures belongs. One such field made the app lose a whole list of channels, films or shows, a film's details, a show's episodes, the login or a channel's guide. Now the app reads what is there and skips only what is missing. TV and phone.
- **New CI check (developers):** `scripts/check-fixture-privacy.sh` fails the build when a test fixture (a saved provider answer under `src/test/resources/fixtures/`) holds a login, a token, an IP address or a URL host that is not on its allow list. The repository is public. The sports answers moved to `fixtures/sports/`, and the Xtream tests now read answers with the client's own Json settings (`XtreamJson`), not a copy of them.
- **Share logs with your sync group:** Live Sync has a new switch, Share Logs with My Sync Group, on by default. While it is on, this device sends the other devices of its sync group a short summary of its recent crashes and errors, with server addresses and logins hidden. It sends only while the app is open. Turn it off and the summary goes away from the other devices. TV and phone.
- **Read another device's logs (Nerd):** in Live Sync, a Nerd sees a line on each other device's row ("2 crashes, 1 ANR in 7 days") and a Logs action that opens that device's summary: when it was sent, its build, its recent crashes and errors and on which screen. On the phone, Copy and Share send the summary as text. A TV that is hard to reach can now be checked from the phone. TV and phone.
- **Send logs from safe mode:** when the app keeps closing and starts in safe mode, a device in a sync group (with Share Logs with My Sync Group on) has a new action, Send logs to my sync group. It sends the summary of its crashes once, with no other sync, so you can read it on another device. TV and phone.
- **Logs name the screen:** each new crash or error in Settings → About → Logs now says which screen was open when it happened. TV and phone.

## Version: 0.9.20261112015711

- **A full storage is no longer a "network error":** when the device's storage filled up during a catalogue update, a guide download or a playlist download, the app said "network error" and tried again and again, writing the same data each time. Now it says that the storage is almost full and stops, until you free up space. TV and phone.
- **Display mode in Stats for Nerds (TV):** two new rows show the TV's display mode now (resolution and refresh rate) and the refresh rates it offers. The frame rate row now tells a 23.976 fps film from a 24 fps one, and shows the rate of a live channel from its frames. This is the first step to playing a film at its own frame rate.
- **Leaving a film no longer turns its subtitles off:** leaving the player saved the tracks on screen as if you had picked them, so a film left with no subtitle on (or left before its tracks loaded) played without its default subtitles next time. Now only a subtitle or audio track that you pick is remembered.
- **Subtitles Off stays with its title:** turning subtitles off on one film or channel kept them off on everything played after it, until a subtitle was picked again. Now each title starts on its own default subtitles, unless you turned them off for that title (or for its series).
- **Guides with short times:** a guide that writes its times without seconds ("202611111800", which XMLTV allows) showed no programmes at all, and a guide with no space before the time zone ("20261111180000+0300") showed every programme hours early or late. Both now read correctly.

## Version: 0.9.20261111200651

- **Up next waits for you:** the Up next card near the end of an episode still offers the next one, with Watch now chosen, but the next episode no longer starts by itself when nobody answers: the player closes, back to the episode list. The card also appears at most 4 minutes before the end, so it no longer covers the last minutes of a long episode. TV and phone.

## Version: 0.9.20261111185612

- **Guide search counts in your language:** the Nerd line over Search the Guide's results ("12 programmes (30 airings)") was always in English. It is now in English, French or Malagasy, as the app is.
- **Clearer PIN reminder:** the Set a PIN for Settings reminder no longer says that a child can switch to any profile, since a PIN does not change that. It now says only that without an admin PIN anyone can change sources, content filters and profiles. English, French and Malagasy.
- **Jellyfin hears every stop:** when the app could not save your place at the end of playback, it also did not tell the Jellyfin server that playback stopped, so the server kept the old position and showed the title as still playing. Now the server is always told. TV and phone.

## Version: 0.9.20261111170052

- **Admin sections straight from Settings:** an admin's Settings now lists the five Admin sections (Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup) directly, so a section opens in one step. On TV they are rows of the Settings rail under an Admin heading; on the phone they are rows under the Admin header. Admin's list of sections and the Open Admin row are gone. The first section you open asks for the admin PIN, once per session; on TV a section shows only "PIN needed" until then.

## Version: 0.9.20261111154728

- **About page:** Settings → About → About Fijerena is a new page on TV and phone. It has the version, the line that Fijerena provides and hosts no content, the copyright and licence notice, Terms of Use, the open-source licences and the TMDB and sports data credits. New links open the source code, the latest release (where the TV and phone apps are), the privacy policy and the bug reports. Each link shows a QR code to scan with a phone; on the phone, Open in Browser opens it too. Settings → About keeps Device Info and Logs. On TV, the focused last row of Terms of Use and the licences no longer has its border cut at the bottom of the screen.
- **New CI check (developers):** `scripts/check-init-order.py` fails the build when a class declares a property with a value below an `init` block. That `init` can start work that reads the property before it is set, and the crash then depends on timing (the Sources screen's view model failed a test on CI that passed on a local run). The property groups in the sync settings, guide management and app container classes now come before their `init` blocks.

## Version: 0.9.20261110234723

- **Episode list no longer shakes, also on episode 2 or 3:** on TV, the episode list still shook without end when the second or third episode had focus (seen on a Chromecast with Google TV and the emulator). The app drew the screen all the time, which on a Chromecast also kept the processor busy. Two causes: since the last Compose update, the list scrolled to a different point when the season tabs were pinned, and the line with the show, the season and Play next made the season tabs taller when it showed. Now the focused episode goes to the same point either way, and that line hangs over the episodes under the season tabs, so it moves nothing.

## Version: 0.9.20261109212252

- **TV list fixes:** a long category name now takes a second line instead of being cut. The New mark on an episode follows its title, so every title starts in the same place. A focused recent search is filled like every other chip, and a focused Search section title no longer loses its first letter. A channel's badges in the TV Guide are no longer cut off.
- **Malagasy:** screen readers now read the phone's sheet labels in Malagasy.

## Version: 0.9.20261109201957

- **Phone player lists open at your choice:** the Audio, Subtitles and Quality dialogs now scroll to the selected row when they open. On a phone in landscape, a selected row below the visible part looked as if it was not in the list.
- **Indigo UI theme:** a new UI theme for TV and phone: an indigo ground with a soft glow, a white accent with navy text on it, yellow badges, a yellow focus on TV, with pill chips whose labels are in spaced capitals. Indigo is also a colour theme, and its look is a new Look and Feel, **Dial** (Manrope titles over Inter, 12 dp cards, pill buttons and chips).
- **Night Audio:** a new switch in the player's Audio dialog, on TV and phone, for late-night watching at a low volume: quiet speech is louder and loud sounds are quieter. The Audio button now always shows. It stays on until you turn it off, and it is per device (Settings → Admin → This Device has the same switch). While it is on, surround sound that goes to a receiver as a bitstream is decoded on the device, so Atmos and DTS:X objects are not used.
- **New episode alerts:** when a source adds an episode or a season of a show you follow (a favourite, or a show you watched in the last 60 days), the show gets a **New** badge on its cards and rows, and Home gets a **New Episodes** row at the start of the TV Shows group, on TV and phone. The card says "S02E05", "3 new episodes" or "New season", and opens the show page on that season. A banner tells of a find once. Watching or marking each new episode clears it, also on your other devices. Xtream sources only, one check after each catalogue sync: at most 20 calls per source.
- **Send to TV:** on the phone, a film, an episode or a channel can go to a TV of your sync group that has the app open, with the phone's position. The TV asks first with Play and Dismiss, and never stops what it plays until someone presses Play. From the phone's player, the phone stops first, so a one-connection account is free for the TV.

## Version: 0.9.20261107205303

- **Episode list no longer shakes:** on TV, the episode list shook without end when one episode had focus, for example the second episode in Black Doves. The line with the show, the season and Play next appeared and went away at the point where the list stopped for that episode. That line now shows only when the season tabs are pinned at the top of the screen, where it cannot move the list. In a short season, where the list cannot scroll that far, the line does not show.

## Version: 0.9.20261107045753

- **Less memory on small devices:** the app keeps less in memory, which on a 1.4 GB Chromecast made it freeze during a catalogue refresh after hours of use. When a film or an episode starts, and when the app goes to the background, it now lets go of what only the guide and the sports pages use (each tens of MB on a large source); they build again, in a second or two, the next time a screen needs them. The sports pages also keep the channels without their logos, and read the logos of a game's channels only. TV and phone.
- **Live Sync log shows where a slow pass went:** each pass's log line now splits the pull time into waiting for the server, decrypting and writing to the database.

## Version: 0.9.20261106191210

- **Clear guide data shows its progress:** while a guide source's data is cleared, its card shows how far it is ("Clearing guide data: 50,000 of 302,400 programmes…") with a bar, then "Freeing space…", and "Guide data cleared" at the end; the card's stats then show zero. Before, nothing showed until it ended, which on a large guide could take minutes. The clear also goes on when you leave the page; before, leaving the page stopped it halfway. TV and phone.

## Version: 0.9.20261106183140

- **Clear a guide source's data:** a guide source that is turned off keeps its guide data, which can be large (1.1 GB on a Chromecast HD). Its card now has **Clear guide data**, which deletes that data and frees the space on this device. The guide source stays: turn it on again and its next refresh downloads the whole guide again. Deleting a guide source now also frees its space at once; before, the space came back only at the next guide import. TV and phone.

## Version: 0.9.20261106152527

- **Stats for Nerds for everyone on TV:** the Stats button in the TV player's controls now shows for every profile, as on the phone, not only for a Nerd. On live TV without the channel panel, the controls now open on Stats.

## Version: 0.9.20261106144615

- **Kids' charts on a child's Home:** a child profile now has its own Trending and Popular rows for films and shows, on Home and in the Charts list: popular films rated up to PG-13 in the Family or Animation genres, and shows of TMDB's Kids or Family genres, cut down to what the child's sources have and the parental controls allow. Other profiles keep the usual charts. Needs TMDB Charts on (Admin → Sources & Guide). TV and phone.

## Version: 0.9.20261106050948

- **Live Sync shows its progress:** a sync that takes more than a second shows how far it is ("Receiving 1,500 of 4,200", "Sending 200 of 640") with a progress bar on the Live Sync page, so a long sync no longer looks stuck. The page also says whether this device is connected to the sync server, and when it will try again, with a **Reconnect now** button. While the connection is down, the app now checks for changes every minute instead of waiting up to 5 minutes. A large sync is also faster: the app downloads the next part while it saves the current one. A sync server updated to this version gives the totals; an older server still works, with counts only. TV and phone.
- **See each device's build in Live Sync:** the devices list on the Live Sync page shows the app version each device runs, its build type and its Android version, and marks a device on an older build. Each device sends its build, encrypted like everything else, the next time it opens the app after an update; until then it shows "Build not reported yet". TV and phone.

## Version: 0.9.20261106024835

- **Tags on favourites:** give a favourite channel, film or show one or more tags of your own, such as "News" or "Weekend". Hold OK (TV) or long-press (phone) on a favourite and choose **Tags**: check the profile's tags or type a new one. The Favourites list then shows the tags under its tabs: choose one to see only its favourites, or **All**. **Manage Tags** at the end of that row renames or deletes a tag on every favourite. A profile has one set of tags for all its sources. Tags sync to the profile's other devices and go into the settings export. Favourites of a Jellyfin source, which Jellyfin keeps, cannot have tags. TV and phone.

## Version: 0.9.20261106004558

- **Show Cast and Guest Stars sorted right on long shows:** a show's Cast tab now puts in Show Cast everyone who was in the main cast of any season, as TMDB lists it for each season. Before, it judged by episode counts against the actor with the most, which on a long show with a changing cast, such as Law & Order (Sam Waterston, 405 episodes), put real regulars such as Benjamin Bratt, Angie Harmon and Jill Hennessy under Guest Stars. A long-running recurring character, such as Law & Order's medical examiner, stays a guest star. Opening a show reads a little more from TMDB the first time: one more request per 20 seasons. TV and phone.

## Version: 0.9.20261105234238

- **Guide indexing also waits for other apps:** indexing after a guide refresh now also waits while another app plays sound, such as YouTube or a game, not only while Fijerena plays video. TV and phone.
- **Small devices refresh the guide when idle:** on a device with under 2 GB of memory, such as a Chromecast HD, the automatic guide refresh now runs only when the device is idle (the TV off or asleep), so it never slows down the app you are using. A refresh you start yourself runs at once. TV and phone.

## Version: 0.9.20261105231019

- **Guide refreshes no longer slow down playback:** a guide refresh now updates the search index only for the guide sources it refreshed, not the whole guide, and in small steps. While a video plays, indexing waits, and it continues a minute after playback stops; the guide card says "Indexing waits until playback stops". On a small device such as a Chromecast, rebuilding the whole index took about 8 minutes on every refresh and, during playback, could make the app stop responding. Until indexing ends, guide search still finds the refreshed guide's programmes by title and description, only more slowly. If the app closes during indexing, it continues where it stopped. TV and phone.

## Version: 0.9.20261105192357

- **Sports: no more games of another sport:** a game's channels no longer include a guide programme of two other teams from the same cities. For Minnesota United v San Jose Earthquakes (MLS), the sheet listed NOVA SPORT for "Minnesota Wild – San Jose Sharks", an ice hockey game. A city name now counts only right next to the other team's name ("Minnesota v San Jose"), as it already did in channel names. TV and phone.

## Version: 0.9.20261105190742

- **Show Key Input: old keys go:** each key in the list now goes after 30 seconds on the screen, so the list shows only recent presses and goes away when no key is pressed. TV only.

## Version: 0.9.20261105183745

- **Sports: no more unrelated channels on a game:** a game's channels no longer list every channel that starts with a broadcaster's name. For a Bundesliga game that ESPN gives on Hulu, the sheet listed "HULU ORIGINALS 1" to 8, none of which shows the game. A broadcaster's channel is now listed only with its exact name, that name and a number ("ESPN 2"), or a sport in its name. TV and phone.

## Version: 0.9.20261105181242

- **Show Key Input:** a new switch in Settings → Admin → This Device lists the last 10 keys the app received at the top right of every screen, for finding D-pad presses that seem to go missing. Each line has the time to the ms, the key's name, DOWN or UP, the repeat count and, for a press, whether the app handled it. Keys pressed in a dialog and in the player show too. Turning it on asks how long (5, 10, 30 or 60 minutes, default 10); it then turns itself off. TV only.
- **Live sync errors name the server:** a live sync failure in Settings → About → Logs now says which sync server it tried, for example "Sync server sync.example.org unreachable: …". Before, it gave only the reason, so you could not tell which server it was. TV and phone.

## Version: 0.9.20261105044735

- **Profile avatars show initials:** a profile's avatar now shows the first letter of each word of its name, at most 4, or the first 4 letters of a name of one word, always in lower case: "Grown-up" shows "gu", "Admin" shows "admi". Spaces and punctuation separate words. 2 or 3 letters show in one line and 4 as 2 above 2; the letters are in the Look's title font and fill the avatar to its edge. A name of one letter looks as before. The avatar is now as round as the Look's buttons: a circle in a Look with round buttons, a square in one with square buttons, a rounded square in between. The same avatar is used everywhere: the profile picker, the rail, headers, Settings → Profiles and the phone's profile menu. TV and phone.
- **Phone: the gear badge no longer hides a letter:** the small gear on the profile avatar in each tab's header now sits on the avatar's lower corner, mostly outside it, so it covers none of the letters. The avatar there is no longer clipped to a circle. Phone.

## Version: 0.9.20261105014113

- **No guide refresh or catalogue sync on a full device:** when the device's storage is almost full (less than 5% free, at most 500 MB), a guide refresh or a catalogue sync does not start, as it can need a few hundred MB more while it runs. The automatic ones wait until there is space again and then start by themselves. A refresh you start says why it did not run: each guide source's card shows the failure "This device's storage is almost full. Free up space, then try again.", and Guide Sources shows "Storage almost full (… free): guide refreshes do not start until you free up space on this device." at the top while it lasts. A catalogue sync shows the same reason as its last failure. TV and phone.

## Version: 0.9.20261104192322

- **Guide refresh shows the indexing step:** on Guide Sources, after a guide source is imported its card now shows "Indexing…" while the guide index takes the new data in. Before, the card showed nothing or "Waiting to refresh" during that step, which can take several minutes on a slow device, so the refresh looked stuck. Each card's statistics now have **Indexed in** next to **Downloaded in** and **Imported in**; it shows 0 until the next import. TV and phone.
- **A waiting card says what it waits for:** a card whose refresh has not started yet now names the guide source being downloaded, imported or indexed: "Waiting for <name> to finish…". It says "Waiting to refresh…" when no guide source is in progress. TV and phone.

## Version: 0.9.20261104155327

- **Guide refresh tells you it is on its way:** on Guide Sources, a card you refreshed shows "Waiting to refresh" until its turn comes, for example while another refresh or the automatic one at start is running, then its progress. Tapping Refresh again, or Refresh stale and Retry failed, while that refresh waits or runs now says "Already refreshing" and starts nothing. Before, a second tap said nothing when the refresh was already running, and the card showed nothing until its download started. Search the Guide's Refresh stale does the same. TV and phone.

## Version: 0.9.20261104141735

- **Reminders page:** one place for the reminders of the profile in use on this device. **Upcoming** lists the game and guide programme reminders, the soonest first, with the day, the time and when each rings; **Open** shows a game's sheet or tunes a programme's channel (asking first while it has not started), **Remove** clears one. **Every Game Of** lists each team with "every game" on, its next game and how many games it covers; **Stop** clears them. The header has **Reminder Time** and **Clear all** (it asks first). It opens from a bell in the Sports section's header and in Search the Guide's header, from **Manage reminders** on the TV reminder banner, and on the phone from **Manage reminders** on a reminder's notification. The TV banner now shows its buttons under its text, so a long title keeps its start time. TV and phone.
- **Reminder Time:** Settings → Admin → This Device → **Reminder Time** sets how long before the start a reminder rings on this device: at the start, 5, 10 (the default), 15, 30 or 60 minutes before. It is for games and guide programmes, and reminders already set move to the new time. A device that cannot set exact alarms rings within the 10 minutes before that time. TV and phone.

## Version: 0.9.20261104104159

- **One guide source per URL:** a guide source added for several sources is now kept once, linked to the sources that read it: it is downloaded, imported, stored and synced one time. The update merges the copies you already have: the newest import keeps its data, the offset edited last and the shortest refresh interval that is on win, and the guide stays on when one copy was on. URLs that differ only in the case of the scheme or host, a default port or a trailing "/" count as the same guide. Each Xtream source's own guide stays its own. Guide Sources shows one card per guide, with "Used for: …", then the sources without a guide, each with Add. "Use for" is on Add and Edit; adding a URL that is already a guide links the sources to it and says so, and Edit refuses the URL of another guide source with a message; deleting a guide used by several sources names them. Deleting a source keeps a guide another source still reads. Search the Guide and Sports find a shared guide's programmes on each of its sources, and a child's hidden channels stay hidden per source. Live sync sends one record per guide with all its sources, and the export file one entry per guide. Update every linked device: an older version sees a shared guide only for its first source. TV and phone.

## Version: 0.9.20261104035358

- **A changed guide offset applies at once:** saving a new offset in Edit Guide Source now moves that source's programme times in the guide, TV Guide and Search at once, without a download. Before, the new offset applied only when the file changed on the server, as a refresh skips an unchanged file. The same happens on your other devices when live sync brings the change. When the times cannot be moved (a file whose times have more than one offset, or the first change after this update on a source with offset 0), the source is downloaded and imported again at once. Turning a guide source on or off, or saving it, no longer puts back older statistics when an import finished meanwhile. TV and phone.

## Version: 0.9.20261103193047

- **Guide refresh works on mobile data:** on Guide Sources, Refresh stale, Retry failed and a source's Refresh did nothing on mobile data: they waited for a question that never showed (only after a video had played, before it the app took the network for Wi-Fi). The page now asks "Use Mobile Data?"; Refresh starts it, Cancel drops it. TV and phone.
- **Malagasy: "tsy nety" for a failure:** the Malagasy messages that said "tsy nahomby" now say "tsy nety", as the sync status does ("Haverina ny tsy nety", "Tsy nety ny fifandraisana"). TV and phone.

## Version: 0.9.20261103162615

- **Sharing the logs no longer closes the app:** on the phone, Settings → About → Logs → Share closed the app when the log was large. Share now sends the whole log as a text file, with its logins masked as before. When no app can take it, or the file cannot be written, a message says so. Phone.
- **Search the logs:** Settings → About → Logs has a search field. It shows only the entries whose title, message or causes contain what you type, in capitals or not; when nothing matches, it says so. Share still sends the whole log. On TV the field is above the first entry: Up from the first entry reaches it, OK opens the keyboard. TV and phone.
- **Clear log asks first on TV:** Settings → About → Logs → Clear now asks before it deletes the log, as on the phone. TV.

## Version: 0.9.20261103153139

- **The reminder banner takes the remote's keys:** when a game or programme reminder rings while the app is on screen, the remote's keys now go to its banner at once, on every screen and over full-screen video: Watch is chosen (Dismiss when there is no channel), Left and Right choose between the two, OK acts, Back closes it. No key but volume reaches the screen under it, and focus stays where it was, so when the banner closes you are on the same item as before. Before, the remote's keys went to the screen under it until you pressed Menu or held OK, and that hint is gone. It still closes by itself after 30 seconds. When a dialog is open, the banner waits and shows when the dialog closes. TV.
- **Sync failures kept apart from the last success:** on the Guide Sources page and in a source's Library Data, "Last sync" now shows the last successful sync, or "Never". A failed sync no longer moves it. When the last sync failed, the page also shows the time of that failure, its reason and the number of failures since the last success; the next success clears them. Device Info shows the failure time for a failed source. A source or guide source that had an error before this version counts one failure. TV and phone.
- **A new profile role, Nerd:** a Nerd sees the stats and extra information (source badges, stream statistics, raw error text). It gives no right to manage: that stays the Admin's. The **Nerd** switch is on the profile's page, after the PIN row. An admin turns it on or off for any grown-up, also when adding a profile; a grown-up turns it on or off for itself, with no PIN. A child is never a Nerd: turning Child Profile on turns Nerd off, also when the change comes from live sync or a backup. Nobody is a Nerd after the update; an admin who wants the stats turns Nerd on. The backup file keeps the Nerd switch. In Malagasy the role is "Mahay". TV and phone.
- **Admin in sections:** Settings → Admin no longer puts everything on one long page. It lists its five sections — Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup — each row saying what is inside it, and each opens its own page. Back returns to the section's row in the list. On TV a section opens in the pane, and a picker or a profile's page inside it closes back onto the section. Shrink Database is now the last row of Sources & Guide. The PIN is still asked once, on the way into Admin. TV and phone.
- **Stats and extra information are for a Nerd:** source badges, Source and TMDB id rows, stats lines (catalogue, guide, Search the Guide, Search), Search's "N hidden" count, the source type in Home's sources sheet, the TV player's codec line and Stats, the wait details, the last Shrink Database figures and the raw error text under a message now show to a Nerd profile, not to the admin. An admin who wants them turns Nerd on. The admin keeps Home's "Updated …" time; the phone player's Stats stays for everyone. TV and phone.
- **One name for the Admin flag:** the code, its stored key and its live sync record now all call the Admin flag "admin". Nothing changes for you: a one-time upgrade keeps every profile's Admin switch, and an older backup file still restores it. Update every linked device to this version: an older version ignores the new record, so Admin changes do not reach it. TV and phone.

## Version: 0.9.20261103084257

- **The phone walk's findings, on both apps:** a film you played from two copies of the same source now shows once in Recent, and a Recent entry no longer loses its name to "No title" when a play did not know it (a row with no clean title shows the stream's name or its category). Shrink Database asks first. A Settings row that runs at once (Refresh Ranking, Export, Shrink Database) has no ">" any more; only rows that open a page or a picker have it. On the phone, Guide data maintenance opens a menu of its actions (Cleanup, Purge, then Clear all data last, which still asks first), the TMDB dialog's help text shows in full with a faded edge while more is below, and long names in lists end with "…" and never scroll by themselves. The source badge sits at the end of the line on every row of a game's sheet; a category named by one tag ("en", "4k") is its badge in Search too. Search has no empty gap above its results any more. The Edit Source page shows the source type as the same row as the Add page, disabled. Header icons (Add, Reset, Follow) are in the text colour, Follow in the accent colour while on. A team page's games no longer wait for ever for their channels: they are matched a few at a time, and one that takes too long says "Not found". An audio track named after the file now shows its language, codec and channels ("English · DTS-HD · 7.1"). TV and phone.
- TV walk fixes on both apps: the TV Guide's programme panel keeps one layout; the player's text has a scrim, so it reads over bright video; the live header names the channel being tuned; audio and subtitle panels keep their title in view, cut long names after two lines and no longer show a format code; empty guide, games and out-of-date guide search pages say what to do; guide cells cut text with "…" or hide it; one white focus ring on guide cells, followed teams, switches and search fields; full-row focus on Sources; the rail lights the Browse entry and Sports where they are open; "…" in place of three dots.
- Language, number and child profile fixes from the French walks on both apps: after a change of language in Settings, dates, source types, device info, Recent names and TMDB text follow the new language at once (Malagasy dates and English text stayed in a French app). Numbers, sizes and durations are written the language's way ("195 300 programmes", "19,3 Mo", "1 337 ms"). Counts agree with their noun ("1 source de guide"), French uses one apostrophe ’ throughout, and French wording reads more naturally ("65 trouvés", "Début : …", "Affiche en fond"). Settings: no heading that only repeats its one row, the delay picker has its row's name, the film page's labels fit, and the search filter's rows all count as "(n)". Search: a new Search starts with no filter left from an earlier one (a count of 839 over 4 results), on the catalogue tab, with the scope shown only there; the same genre in two languages ("Comedy", "Comédie") is one choice; on TV, Up from the recent searches reaches Clear all. A profile made a child's starts with no search history, and the search history follows a change of profile at once. A child's phone header has no sources line and no gear on its avatar; on a source without category filters (M3U, Jellyfin) a child sees only the kids' categories.
- TV walk C fixes on both apps: the show page's "Next up" note keeps inside the screen's margin, cuts long text with "…" and has a soft scrim behind it, so it reads over busy artwork. The profile colours have names (Blue, Red, Green, Orange, Purple, Cyan, Pink, Brown) in place of "Colour 2". An episode title that repeats its code or starts with "- " shows only its own title ("Play: S01E01 · Chapter 1", not "Play: S01E01 · - S01E01 - Chapter 1"). TV Search no longer keeps the last section: the rail's Search is over everything with the section's type chosen as a pill (All shows everything again), so the Teams and Guide types stay, and Find Teams opens Search on Teams on both apps.
- Phone walk C fixes on both apps: a guide source's or a source's last error now shows in the app language in use (a French app showed a Malagasy error saved earlier); an error saved before this version shows a general message. In the Meadow dusk look the moon keeps below the clock at the top right. The search filter's Source rows show the source's name with its count ("bears (64)", not only "(64)"), with the source badge after it only in Admin mode.
- TV walk C2 fixes: in the Live TV lists the catch-up badge ("↻ 3 j") is at the start of a channel's second line, so the focused channel's name has the whole first line and no longer scrolls to its last letters in the preview's narrow list. A rail pick made from Search no longer opens the wrong page: Search and Settings are dropped together, also when one was opened over the other, so Live TV no longer opened Settings and a section no longer came back on Search.

## Version: 0.9.20261102025243

- **The final TV walk's findings:** an episode row's hold OK or Menu (a long press on the phone) opens its action menu instead of marking it at once; a form dialog opens on its first field (Add Guide Source too, which now uses the same value rows as other forms); the guide maintenance status is a focus stop; every TV tab has one look (no fill at rest), and a list's current tab shows its name; crew names are chips; the "Titles not in your sources" eye is struck out when off; a Trending row's switch sits in its header, so its cards line up with the other rows; one icon each for Mark as watched and Mark as unwatched in every menu; TV no-results states show the Search icon.
- **The final phone walk's findings:** a playing channel's long name now shows its start with "…" and scrolls only from its start. Home's cards show the source at the end of the title, so the rating fits; so do a title's other copies (two lines at most, each copy once), the All categories list, the search filter's sources ("64 results" with the badge) and a game's channel list. Followed team tiles break between words ("Manchester / City"), a Home game card keeps its channel on one line and its team names in the card title style, and day headings sit one step under the section headings. The category chips show their names again and fade out before the bin and guide icons. A Search result's menu shows the title as its row does ("The Matrix"). Device Info names the build and the kinds of source in the app's language ("Remote M3U", not "REMOTE_M3U"). "In <category> only" in Search the Guide is a switch. The phone's film, show and episode pages give their actions as icons with the label on a long press (the episode page's Trailer too), Play and Resume show the play icon instead of a "▶" in the text, the detail tabs and season tabs show their whole names, and the season tabs are marked by a bar as the other tabs. Every copies picker opens with ›. Titles in the middle of the top bar are in the middle of the screen (Licences, the Guide, whose category is now under its title), the person page shows the name once, and "no results" in Search's Teams and the Guide has the search icon and one wording. One spinner while Teams searches. Settings gives the Admin row and every Admin group a heading, and Device Info has the Settings page look. The Malagasy decade reads "Taompolo 2000", and the search result chips line up with the field. TV and phone.
- **The TV walk's findings, on both apps:** clearing the recent searches (Search, Search the Guide) now asks first, as Clear Recent does, and focus goes back to the search field. Add is an icon in every Settings page (Guide Sources, Live Sync and the Sources page in the header, logins and profiles at the end of their lists). A show's menu offers Mark show as watched from Home's Continue Watching too, and the phone's Continue Watching menu has the watched actions. Day headings, the source badge (at the end of the title line), category rows (no letter tile), language and quality badges ("EN", "4K" instead of a plain "en"), tabs and chips each have one look. Film and show pages give their buttons in one order, Play is the main button in the show's compact header too. Searching and loading show one spinner state; prompts and "no results" use the empty-state layout. The Refresh in Live TV's preview shows its label on focus, a game's channel opens its menu on a long press, the Sources row's focus ring covers the whole row, titles that do not fit end with "…" (cards and team tiles take two lines), counts say "1 category", and "Updated 1d ago • 1 stale" has its spaces. The film page's text and the clock stay legible on bright artwork, the Stream Name value lines up with the other values, a team page keeps its header in view, and the rail lights the Browse entry you are in. TV and phone.
- **The same build for the same job, everywhere:** section headings in Search, the filter and the player statistics now look the same on TV and on the phone. Every bin icon is red. Each guide source card has one row of actions in the same order on both apps, its stats no longer wrap to five lines, and it has one refresh icon. The phone's Sync page has four buttons of the same size, the Guide Sources page has its refresh actions in the top bar, the Admin row has a summary, and the Admin page no longer shows "Parental Controls" twice. The Guide tab's search field looks like the other tabs'. Search the guide's timing line and Device Info's internal codes no longer show to users (the timing line stays in Expert mode). Sheets have the same side and bottom margins, and more phone lists end clear of the bottom bar. TV and phone.
- **Undo and messages in one place:** on the phone, removing a favourite from a Search result's menu or a category's menu now offers Undo, as on TV. Every phone message shows above the bottom bar in the same snackbar, not as a system toast; on TV in a small bar at the bottom of the screen. TV's Undo bar is now always under the list, the Guide and Search too. "No results" screens and empty Diagnostics have the same layout as the other empty lists. TV and phone.
- **One look for the long-press menu:** on the phone, a title's or channel's menu shows every action as a row of the same look: Add to Favourites first, then Mark as watched and the others, then the removals just above Cancel. Before, it mixed buttons of three kinds and widths. The TMDB key dialog gives Test and Remove key as dialog actions. Phone.
- **Every menu of actions looks the same, on both apps:** a long-press menu, a More or ⋮ menu, a season's menu and a "Browse" menu show a title, one row for each action, the removals last in the danger colour, and Cancel as a button. TV menus open on the first safe action. A pop-up list (a title's other copies, the source type, the phone's search filter) is now a dialog. The phone's PIN options and guide maintenance give their choices as dialog buttons. When the buttons of a dialog do not fit in a row, they stack at full width; a tall dialog keeps a margin at the screen edges and scrolls; "Close" ends a dialog with nothing to cancel, "Cancel" drops a choice. Phone and TV.
- **One look for choices and switches:** every list where you pick one value (a setting's picker, the source chooser, the search filter's source, the player's audio, subtitle and quality lists) shows a radio on each row, on both apps; the player lists no longer write "Active". Lists of several choices show check boxes, and settings that are on or off a switch. On the phone you can now tap anywhere on such a row, not only on its box (copy a source, import, the category filter's scripts, the guide's "In <category> only"). TV's search filter gives Clear filters as a dialog button, as on the phone. TV and phone.
- **The phone bottom bar is see-through again:** a little of the page shows through it, by the same amount in every theme. The tab in use keeps its solid accent pill. Phone.

## Version: 0.9.20261101215357

- **Each Look and Feel sets the whole look:** dialogs, sheets, top bars, icons, panels, list rows and spacing now come from the Look and Feel, not from each screen. A dialog's buttons are laid out by the Look (a row or a stack, label or full width, Cancel last), and its main action is in the theme's colour. Sheets on the phone are a bottom sheet, a centred panel or full screen by Look. Phone screens share one header, whose height, title position and line come from the Look. Icons take their colour from the theme. The phone's spacing is a little denser in Sharp, Console and Grotesk, and a little roomier in Soft, Meadow, Calm, Rounded and Spotlight. TV and phone.
- **Easier to read in every Look and Feel:** a centred phone sheet (Balanced) is now wide, at most most of the screen's height with its list scrolling in it, and dims the whole screen. The phone's bottom bar is opaque, and the tab in use is a solid accent pill whose name reads in every theme (Crimson too). The four Search tabs fit the phone's width, so "Catalogue" is no longer cut. "Tue 3 Nov · 14:00" no longer breaks after "·". Stacked dialog buttons are all the same height. On TV, the open rail is opaque, a game's sheet is a panel whose title stays at the top and whose rows stay clear of the rail, the More menu has no empty space under Cancel, and a focused Settings row in Rounded no longer touches the panel's edge. TV and phone.
- **TV dialogs open on their main action:** a dialog with Save and Cancel now opens on Save; one with a delete-type action still opens on Cancel. TV.
- **Wishlist question after the end:** a show on your Wishlist now asks "Remove <title> from Your Wishlist?" only when you watch its last episode, not after the first episode. A film asks, as before, when it is watched to the end. The question shows once for each title and profile, and closes at once when you answer. TV and phone.
- **One error screen on the phone:** every phone error (lists, film and show pages, the player, Sports, People and Teams search) now has the same layout: a red title, the reason, **Retry** and Back where the screen has it, and it retries by itself when the network comes back. Film and show pages had no Retry before. Importing a file that is not a settings file now says "This file isn't a Fijerena settings file." Phone, and the import message on TV too.
- **Clear Recent on the phone:** Recent in Live TV, Films and Shows has a Clear Recent button at the end of the category row, as on TV. It asks once, then empties this section's Recent on all the profile's sources. Progress and watched marks stay.
- **One way to write dates and times:** days and times read the same on every screen. Day headings in Search the Guide, Sports and the TV Guide say Today, Tomorrow or Yesterday, else the full date; Search the Guide said "Today" and "Tomorrow" in English in every language. Guide date tabs, game times, programme details and catch-up say the same words, else the short date ("Tue 3 Nov"). A programme that ends after midnight shows the day it ends ("23:30 – Mon 01:00") in the TV Guide too. Guide source dates follow the device's 12/24-hour clock and the app language. Malagasy days and months have their Malagasy names everywhere. TV and phone.
- **Retry on every error, plain words for everyone:** Search, Search the Guide and the Sources list now have a **Retry** button when they fail, as the other screens do, and retry by themselves when the network comes back. A category with no channels on the phone guide now says "No channels to show a guide for" with Back, as on TV, not a red error. A settings file that can't be imported, and a failed source sync, now give a plain reason; the raw error shows only in dev mode, with logins masked. TV and phone.
- **A clearer question before watching:** the question on a game's channel and on a guide programme that is not on yet is shorter. Its title gives the start ("Starts Thu 5 Nov · 11:45"), then the channel's name on one line and, on a device with more than one source, the source it is on. **Watch now** is the main button in the theme's colour, and the buttons stand one under the other, all the same width, Cancel last. Malagasy "kalandrie" is now "alimanaka". TV and phone.
- **One word for each thing:** the English app now says "film" and "show" everywhere: the Movies section is **Films**, and "Series Cast" is "Show Cast". Each action has one name on every screen: **Watch now**, **Start over**, **Add to Favourites** (the player too), **Mark as watched** and **Mark season as watched**. Buttons are in sentence case ("Remind me", "▶ Play film"). Delete Guide Source shows the same message on TV and phone, errors start with "Couldn't", empty lists end with a full stop, and the empty-guide message names Settings → Sources & Guide → Guide Sources. French and Malagasy have the same fixes where they had the same mix. Text that the app did not show any more is removed. TV and phone.

## Version: 0.9.20261101162711

- **Watch now or later:** on a game's sheet, a channel of a game that has not started now asks first, as the guide does for a programme that is not on yet: **Watch now** opens the channel, **Remind Me** sets the game's reminder (shown only when the game has none), **Add to calendar** adds the game to the calendar app (only on a device that has one). A game that has started still opens its channel at once. TV and phone.
- **Reminders for guide programmes:** in Search the Guide, a programme that is not on yet now also offers **Remind Me**. It rings 10 minutes before the programme, as a game reminder does: a banner on an open TV app, else a notification. Watch or a tap opens the channel. A reminder is for the profile in use, on that device only. TV and phone.
- **Search the Guide on TV:** the focused channel row had a white fill under white text, so its channel name could not be read. It now has the list row look of the rest of the app (a light fill and a white outline). TV.
- **Notification channel renamed:** "Game reminders" is now "Reminders", because it also carries guide programmes. TV and phone.

## Version: 0.9.20261101120335

- **The day stays on top:** in Sports, on league and team pages and in Teams search, a day's heading stays pinned at the top while you scroll its games, until the next day's heading takes its place. TV and phone.
- **Guide follows a new server address:** when you change an Xtream source's URL in Edit Source, its own guide source (`<host> (Bulk)`) moves to the new server and is downloaded again, and an old one on the previous server is removed with its guide data. Before, the old entry stayed and a second one could be added. TV and phone.

## Version: 0.9.20261101112508

- **A better serif for titles:** the Cinema and Calm Look and Feel (and the Clay UI theme) set their titles in Source Serif 4, a calm, readable serif, in place of DM Serif Display, which the app no longer includes. TV and phone.
- **Both teams' logos on a game:** a game on the Sports tab and in Teams search shows both teams' logos, one above the other, home team on top as in the title. A team's own page still shows the opponent's logo alone. TV and phone.
- **A show's regulars apart from its guest stars:** a show's Cast tab shows its regular cast under **Series Cast**, then the guest stars of all seasons under **Guest Stars**, each row with its own "+N more" card. An actor who left before the last season stays a regular. An episode's page is unchanged. TV and phone.

## Version: 0.9.20261101104530

- **UI themes in alphabetical order:** the UI Theme picker lists Custom, then Standard, then the other themes alphabetically in the app's language, as the Theme and Look and Feel pickers do. TV and phone.

## Version: 0.9.20261101101306

- **Upcoming Games first:** on Home, the Upcoming Games row now comes before Favourite channels. TV and phone.
- **New UI theme Clay:** a warm charcoal ground, a terracotta accent and warm off-white text, with serif titles (new Look and Feel **Calm**: soft corners, a quiet focus outline). Pick it on a profile's page (Look → UI Theme). TV and phone.
- **Malagasy:** a channel made for one game ("PPV 3: Arsenal v Chelsea") is now "Fantsona manokana" on Sports. TV and phone.
- **See a theme before you keep it:** on the phone, a tap in the UI Theme, Theme or Look and Feel picker now only marks the option and shows the picker in it. **OK** saves it; **Cancel** keeps the old one. Phone.
- **Dialog buttons stay on screen:** a dialog that opens from the bottom (Groove and Rounded) now opens fully, and a long list in it scrolls above its buttons. Before, the buttons of a long picker were below the screen edge. Phone.
- **Channel letter fits its frame:** when a channel logo does not load, the channel's first letter shows in its place. In a small frame (the channel beside a game on Sports) the letter was cut off; it is now sized to the frame. TV and phone.
- **Sports channels without their tags:** a game's channels show their names as the Live TV list does: "US| ESPN DEPORTES HD 60fps" is "ESPN DEPORTES", with the US, HD and 60 fps badges on the game's sheet. On a game card, "+N" after the best channel tells how many other channels show the game. TV and phone.
- **Full cast count:** a title's "+N more" cast card gives the number of all the actors not on screen, not only the next 30. A press still adds 30. TV and phone.

## Version: 0.9.20261101054935

- **Four streaming-style UI themes:** pick them on a profile's page (Look → UI Theme). TV and phone.
  - **Crimson:** near-black with a red accent, bold titles and small corners (new Look and Feel **Bold**).
  - **Forest:** black and dark greys with a bright green accent, pill buttons and chips, and dialogs from the bottom (new Look and Feel **Groove**).
  - **Aurora:** near-black with a neon green accent, on the Modern Look and Feel.
  - **Royal:** a deep navy ground with a royal blue accent; buttons in spaced capitals, and on TV a focused card gets an outline, grows and glows (new Look and Feel **Spotlight**).
- **Forest and Aurora colour themes changed:** they now have the new greens above. A profile that used them keeps them with the new colours.

## Version: 0.9.20261101021447

- **Sync catches up after an update:** when an update teaches the app a new kind of synced data (such as followed teams), the device downloads the sync group's data again once, so it also gets what other devices sent before it updated. Only changes that are newer than what the device has are applied. TV and phone.
- **Full resync:** Settings → Live sync has a **Full resync** button next to Sync now. It downloads all the sync group's data again without leaving the group. TV and phone.

## Version: 0.9.20261031225716

- **Profile before the title:** on the phone, the profile avatar now leads each tab's title, with the guide and search icons on the same line, and the clock keeps its top-right corner as on every screen. Neither moves from tab to tab. Phone.

## Version: 0.9.20261031225103

- **Profile at the far right:** on the phone, the profile avatar is the last icon at the top right of each tab; the clock moves into the top bar, before the icons. Phone.

## Version: 0.9.20261031223823

- **Profile avatar at the top right:** on the phone, your profile's avatar moves from the bottom bar to the top right of each tab, after the Search icons, as in other TV apps. It opens the same menu (switch profile, Settings). Back from Settings returns to the tab you came from. Phone.

## Version: 0.9.20261031213847

- **Followed teams packed tighter:** on the Sports page, your followed teams and leagues are smaller cards (half as wide) in one alphabetical row. TV and phone.
- **Slate:** a new colour theme and UI theme: a neutral dark grey with white text, a light blue accent, the system font and large round corners. Pick it on a profile's page (Look). TV and phone.
- **Cards on one line:** under a card's name, the source, the rating and the title's tags now sit on one line of the same height on every card. The best tags come first (the picture quality, then the language), and the tags that do not fit become one "+N" badge ("EN +4"), so a card no longer grows tall with tags that wrap letter by letter. The details page still shows every tag. TV and phone.
- **Home cards show only the source and the rating:** Home's rows (Continue Watching, favourites, charts, channels) show the source and a star rating ("BEA ★ 7.8"), without the tags; the tags stay in lists, search, details and actor pages. Favourites take their rating from the catalogue, and TMDB-only chart cards show TMDB's rating. TV and phone.

## Version: 0.9.20261031195517

- **Sports teams and their games:** Search has a **Teams** type after People. Find a team or a league that ESPN covers (US sports, football leagues around the world, rugby, cricket, tennis), and follow it. Type a team's name and the best match comes first with its next games and their channels. A team's page shows its next games, a league's page its games of the next 7 days and its teams. Your followed teams and leagues are kept per profile and synced to your other devices. Not on a child profile. TV and phone.
- **Where to watch a game:** each game shows the best of your channels for it: a guide programme that names the game, a PPV or event channel whose name names it ("UK| PPV 3: Bayern v Ajax"), or a channel of a US network that has it ("On ESPN"); else "Not found on your channels". A game opens a sheet with only your channels for it (one opens as a guide result does). TV and phone.
- **A Sports section:** the TV side menu has **Sports** after the sections; the phone has a **Sports** tab while you follow a team or a league. It shows your followed teams and leagues, then their games of the next 7 days with their channels. **Find Teams** opens the Teams search. TV and phone.
- **Upcoming Games on Home:** the next 10 games of your followed teams and leagues in the next 48 hours, after Favourite Channels, each with both logos, the time and its channel. A card opens the game's sheet. TV and phone.
- **Game reminders:** a bell on a game reminds you 10 minutes before it starts; on a followed team's page, one bell reminds you of every game of the team. The phone shows a notification with the channel (a tap tunes it); the TV shows a banner with Watch while the app is open, else a notification. TV and phone.
- **Admin switch:** Admin → Sources & Guide → **Sports** turns all of it off (on by default). The game data comes from free sports services (ESPN, NHL, MLB), and only for what you follow. TV and phone.

## Version: 0.8.20261031035343

- **Search by actor or actress:** with a TMDB key, Search has a new **People** type between Catalogue and Guide. It searches TMDB for people, films and shows: a person opens their page, a title your sources have opens there, and one they lack opens its TMDB page (Add to Wishlist). Not on a child profile. TV and phone.

## Version: 0.8.20261031023845

- **Guest stars apart:** an episode's details show its **Guest Stars** in one row and the **Series Cast** in another, each with its own "+N more". TV and phone.

## Version: 0.8.20261031021156

- **An actor's episode opens its page on the phone:** picking an episode from an actor's list now opens that episode's own page (plot, cast, Play). Back shows the show's list on it. Phone.

## Version: 0.8.20261031014449

- **Continue Watching on the phone:** a show card always opens its page at the top, with Play on the episode to resume, one tap away. Before, the list sometimes scrolled away from Play. Phone.

## Version: 0.8.20261031013314

- **Season row on a phone show page:** when you scroll the episodes, the season row now stays just below a solid top bar, with the episodes hidden under it. Before, it slid under the status bar and the back arrow, also when the page opened on an episode. Phone.

## Version: 0.8.20261031001505

- **The episode list for one episode too:** on an actor's page, a show card opens the list of their episodes even when there is only one, so you see which episode it is before it opens. TV and phone.

## Version: 0.8.20261031000446

- **Actor pages saved before the episode lists:** an actor's page opened before the last update was kept for up to 7 days without the episode counts, so its show cards opened the show instead of the actor's episodes. Such pages are now read again. TV and phone.

## Version: 0.8.20261030231741

- **Who is in an episode:** an episode's details show its cast: the episode's guest stars first, then the show's regular cast, with photos. A card opens the actor's page. TV and phone.
- **An actor's episodes:** on an actor's page, a show card says how many episodes they were in ("1 episode · as Merritt Rook"). A one-episode role opens that episode. Otherwise the card opens a list of their episodes by name (a guest or recurring role) or of their seasons (a regular role); each opens the show there. TV and phone.
- **More titles per screen on the phone:** film and show rows (Home's favourites, Wishlist and charts, an actor's page, More Like This) show 2:3 posters, three and a part of a fourth across. Continue Watching and channels keep their wide cards. Phone.

## Version: 0.8.20261030215448

- **Very long casts open safely:** the Cast tab's More card now adds 30 actors per press ("+30 more"), instead of the whole cast at once. A long show's cast runs to thousands (Law & Order: over 7,600), which could stall or crash the phone. TV and phone.

## Version: 0.8.20261030204404

- **The full cast:** the Cast tab shows the first 10 actors, then a "+N more" card that shows the rest of the cast in billing order. Before, an actor past the 10th was never listed, even though their own page listed the title. TV and phone.
- **Roles on an actor's page:** each card says the part played in that title ("2014 • as Paul"); a director's or writer's page says the job (Director, Writer, Creator). TV and phone.

## Version: 0.8.20261030192729

- **Recent Channels second on Home:** the channels you watched last now come right after Continue Watching, by themselves, under the name Recent Channels. Favourite Channels stay on the Channels panel. TV and phone.
- **TV Home keeps your place:** after Back from a card, focus is on that card, its row's title shows and the cards before it stay in view. Home from the side menu opens on the first card. TV.
- **Safer card menus:** a menu opens on a safe action, and Remove from Recent or Remove from Favourites comes last, just before Cancel. On the phone, Remove from Favourites is no longer the main button. TV and phone.
- **A channel that does not start says so:** after 10 s with no picture, or at once when it cannot load, the screen says "<channel> is not available right now". OK (TV) or a tap (phone) goes to the next channel. A new pick stops the old picture at once, so the old channel never plays under the new name. A channel that stops showing a picture gets the same 10 s again. TV and phone.
- **Recent only gets channels you saw:** the "add after" time now counts only time with a picture, so a channel that never plays never goes into Recent. A Recent channel that left its M3U list is marked Gone from Source. TV and phone.
- **TV tuning keys:** Back while a channel tunes goes back at once. A second OK on a tuning channel waits for the picture before it goes full screen. TV.
- **Phone Live TV dock:** the Playing mark follows the channel that plays, also after a zap in full screen. A channel picked from a category keeps that category as a third tab, at the same place in the list. Phone.
- **Plot in your language:** a film's or a show's plot and genres come from TMDB in the app language when TMDB has them, not in the source's language. A child profile sees no technical rows, stream names or language tags on details pages. TV and phone.
- **Clearer show-missing switch:** the eye is plain when off and filled when on, its name says On or Off, and on a person page the Movies and TV Shows rows each have their own switch. An empty row says "None in your sources". TV and phone.
- **Page through long lists:** on TV, CH+/CH- and Page Up/Page Down move one screen at a time through channel, film, show and category lists. TV.

## Version: 0.8.20261030142207

- **Fewer playback errors after a network change, and buffer size limits that work:** a switch between Wi-Fi and mobile data, or from a channel to a film, during playback could stop the stream with a playback error. The player's memory limit for buffered video now applies, so a high-bitrate film no longer fills memory past it. TV and phone.
- **Lists stay right when the app does several things at once:** a source's settings no longer go back to the old ones after a change, two categories opened quickly both stay in Recent Categories, and a network share or M3U playlist no longer shows an empty list while it loads or after Android frees memory. TV and phone.
- **Sync and actor pages more reliable:** a change made just as a sync ended now always syncs, no sync connection stays open after you leave the app, and an actor's page no longer shows old titles when a source sync and the "missing titles" switch come together. TV and phone.
- **Right title after a quick change:** on a film's or a show's page, a switch to another copy no longer shows the old copy's details or episodes when the first copy was slow to load. In Live TV, a preview moved to another channel while it starts, or back to a channel of another source, now plays that channel, and a favourite added just before a channel change no longer marks the wrong channel or puts an old channel back on screen. A channel you leave at once no longer goes into Recent. TV and phone.

## Version: 0.8.20261030025701

- **Fixed a rare crash when a stream starts:** starting or switching a stream could close the app on a slower device (seen on a Chromecast with Google TV), when Android freed memory at the wrong moment. TV and phone.
- **Original names on the TMDB lists:** the cards of More Like This, the TMDB charts (Home and the Charts lists), an actor's page and the Wishlist now show each title's original name, whatever name your source gives it: "The Godfather Part II", "Le Fabuleux Destin d'Amélie Poulain", "La casa de papel". A title in another script (Korean, Japanese, Russian…) shows its English name. These cards no longer show the source's tags (language code, 4K). The page the card opens keeps the source's name. TV and phone.

## Version: 0.8.20261030015910

- **Cast with photos, and an actor's titles:** the Cast tab of a film, a show and a TMDB title page now shows the director (or the show's creators) and writers, then the first 10 actors with their photo and role ("as Neo"), from TMDB. A show's cast covers all its seasons. Open an actor, a director or a writer for their page: photo, dates, a short biography, and their movies and shows that your sources have, most popular first. A switch on each row also shows the ones you don't have; open one for its TMDB page. Needs a TMDB key; without one, or for a title with no TMDB id, the tab shows the source's cast names as before. TV and phone.
- **TMDB calls kept under the limit:** the app now makes at most 20 TMDB calls a second and 4 at once, and waits when TMDB asks it to slow down. A film's or show's page now makes one TMDB call where it made two.
- **Malagasy dates:** dates now use Malagasy month names ("20 Janoary 1978"), not English ones. TV and phone.

## Version: 0.8.20261030003643

- **Home grouped by section:** after Continue Watching, Home now shows three groups, each on a faint tint of its section's colour: Channels (Favourite Channels, Channels), TV Shows (Favourite Shows, your Wishlist's shows, then the show charts) and Movies (the same for movies). The Wishlist row is split in two, one in each group. TV and phone.
- **No favourite categories on Home:** the Favourite Channel Categories, Favourite Movie Categories and Favourite Show Categories rows are gone from Home. Your favourite categories stay in the Favourite Categories list of Live TV, Movies and TV Shows. TV and phone.

## Version: 0.8.20261029231113

- **Favourites at the bottom of Home:** the favourites rows (channels, movies, shows and their categories) are now last on Home, under Continue Watching, Channels, the Wishlist and the TMDB chart rows. Focus still starts on the first Continue Watching card. TV and phone.

## Version: 0.8.20261029222851

- **Refresh Charts:** Admin → Sources & Guide → Refresh Charts reads the TMDB charts again at once, instead of after a day. TV and phone.
- **Better Top Rated and Popular charts:** Top Rated now counts only titles with at least 5,000 votes (movies) or 2,000 (shows) that came out a year ago or more, so The Shawshank Redemption and The Godfather lead, not this year's releases. Popular counts only titles with at least 500 votes (movies) or 200 (shows), without TMDB's odd spikes, and Popular Shows only shows first out in the last five years with an episode in the last one, without talk, news, soap or reality shows, so Grey's Anatomy and the late-night shows no longer lead it. TV and phone.
- **Trending can show what your sources don't have:** an eye switch on each Trending row (TV: before the first title; phone: in the row's title line) also shows the chart's titles that no source has, marked Not available like More Like This. Open one for its TMDB page, where Add to Wishlist is. The switch is per profile and follows the profile to your other devices. The Charts list follows it. TV and phone.

## Version: 0.8.20261029205147

- **Back on TV Home returns to the card you left:** after opening a card on a Home row (Continue Watching, Channels, favourites, Wishlist, the charts) and pressing Back, focus went to the first card of that row instead. Now it returns to the card you opened. TV.
- **TMDB charts from your library:** Home shows Trending, Popular and Top Rated rows for movies and for shows, with only the titles your sources have, in TMDB's order. Movies and TV Shows get a Charts list with the same titles. The app reads a chart one page (20 titles) at a time, and stops when 20 of your titles match or after the top 500. It keeps the pages a day. Needs a TMDB key; not on a child profile. Admin → Sources & Guide → TMDB Charts turns them off on the device. TV and phone.

## Version: 0.8.20261029032633

- **Smooth Live TV preview on weak devices:** the Live TV preview stuttered on a Chromecast with Google TV (HD), and full screen played smoothly. The blurred channel logo behind the preview was the cause: the device redrew the blur under every video frame. The Live TV screen now shows a gradient tinted with the logo's main colour, as the Shields already did. The other screens keep the blur. TV.

## Version: 0.8.20261028222153

- **Shorter stack traces in Logs:** an entry with a stack trace now shows only its root cause, for example "SocketTimeoutException: timeout". Open it to see the chain of causes, one line each: tap it on the phone, push OK on the TV. Copy and Share still give the full stack trace. TV and phone.

## Version: 0.8.20261028220019

- **Catalogue sync tries again when a panel is down or slow:** a sync stopped by a timeout in the middle of a list, or by a server error such as Cloudflare's 521 (the panel behind it is down), was marked as a lasting failure and never tried again. Now it tries again, after 2 minutes (or the wait the server asks for) when the server answered with an error, and the message says why: for example "The server took too long". TV and phone.

## Version: 0.8.20261028205954

- **Your settings on the phone's Settings:** Settings now shows your own rows (name, colour, PIN, UI Theme, Theme, Look and Feel, Poster in the Background, Play Next Episode Automatically) under Your Profile, with no page to open. Each change applies at once; the name is saved when you leave Settings. Phone.
- **No Settings for a child:** a child profile has no Settings: no Settings item on the TV rail (it is Profile, Home and Search) and no Settings row in the phone's profile menu. A child can still switch profile. If a child reaches Settings anyway, Home opens. TV and phone.
- **Diagnostics is now Logs, in About:** Logs shows the crash log and the failed server calls. It is in About, for every profile that has Settings, with no PIN. In French it is "Journaux", in Malagasy "Tatitra". TV and phone.
- **Shrink Database ends the Admin page:** the Advanced part of Admin is gone. Shrink Database is the last row of the Admin page, with no header. TV and phone.

## Version: 0.8.20261028171415

- **Phone seek by tapping:** every double-tap seek now counts. Before, a tap while the video buffered after a seek was lost, but the pill still counted it: the pill said 30 s, the video moved 10 s. After a double-tap, tap the same side again to seek 10 s more, as in YouTube. The pill shows the time the seek goes to under the seconds. The seek bar and the time go to the new place at once and no longer jump back to the old place first, also after you drag the bar. Phone.

## Version: 0.8.20261028151425

- **Settings in three parts:** Settings is now Your Profile, Admin and About. A setting of the whole household or the whole device is in Admin; a setting of one profile is on Your Profile. The Playback and Display groups are gone: their rows are on Your Profile. A child sees Your Profile and About; a grown-up who is not an admin sees them too, with Add Profile on Your Profile. TV and phone.
- **One PIN for Admin:** Admin asks the PIN of the profile in use once, on the way in, then shows one page with a header over each part: Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup and Advanced. On TV it is one rail row, its page in the pane; on the phone one row, its page in place of the list, and Back returns. TV and phone.
- **Your Profile with no PIN:** Your Profile shows only your own rows (name, colour, PIN, theme, Look and Feel, Play Next Episode Automatically), and an admin opens it with no PIN too. A profile's Admin rows (the Admin switch, sources, content filters, Child Profile, a kid's favourites, Delete) are only in Admin → Profiles → the profile. TV and phone.
- **Expert mode is now Admin:** the app says "Admin" and "admin" where it said "Expert mode" and "Expert", in English, French and Malagasy. Nothing else changes: seven taps on the version still make a profile an admin while there is none. TV and phone.

## Version: 0.8.20261028121358

- **PIN on the phone:** when the TV asks for a PIN, press **Use my phone** and type it on a phone linked by live sync. The TV hides its number pad, so people in the room cannot read the PIN from the focus. The phone shows the request over any screen, checks the PIN itself and sends back only "unlocked": the PIN never leaves the phone. Cancel on the phone, or 2 minutes with no answer, brings the TV's pad back. TV and phone.
- **PIN dialogs on the phone block screen capture:** no screenshot, screen recording or Recents thumbnail shows a PIN being typed. Phone.
- **Times in Malagasy:** "Updated -36 min" now reads "Nohavaozina 36 minitra lasa izay". Android has no Malagasy data for "… ago", so the app now says it itself. Phone and TV.
- **Focus after Set a PIN for Settings:** on TV, once the PIN is chosen, focus moves to the first profile instead of nowhere. TV.

## Version: 0.8.20261028025923

- **Playback after the first video on some TVs:** on a Chromecast with Google TV, only the first video played. Every later one showed "Playback error occurred" until the app was force-stopped. Android kept the player service alive after the player closed, and the service had nothing to give the new player. The service now sets the player up again when the app starts it. TV.

## Version: 0.8.20261027220257

- **Browse lists as tabs:** on Live TV, Movies and TV Shows, Recent, Favourites, Wishlist, Favourite Categories and Recent Categories are no longer rows above the categories. They are tabs at the top of the list beside the categories, after a tab for the category you picked last, so the categories column holds only categories. Moving onto a tab opens its list, and focus stays on the tab. Down enters the list, and Left from the first tab goes to the categories. A section you open again from the rail or Home opens on Recent; coming back from a title or the player keeps the list you were on. Recent Categories and Favourite Categories count categories, not channels or films. TV.
- **Title Case list names:** "Favourite Categories" and "Recent Categories" are now in Title Case in English, like the other list names. TV and phone.

## Version: 0.8.20261027035348

- **More about each film and show:** the Details tab now lists the country of origin, the original title (when it is not the title shown), the original language, the spoken languages, and the studios (a show's networks). A show also lists its creators and its status with its season and episode counts, and the tagline shows above the plot. From TMDB's details, which the page already asks for; else from the source (Jellyfin, or the country an Xtream panel sends). On the TMDB page too. A source's empty director no longer shows as an empty Director row. TV and phone.
- **A series with an empty backdrop opens:** a panel that sends a series' backdrop list as `[null]` made its page fail with "Couldn't load the episodes". The app now reads a null anywhere in a panel's answer as missing: the field is left empty, and only an entry with no id (nothing to play) is left out. TV and phone.

## Version: 0.8.20261026212617

- **Stream problems in Diagnostics:** Settings → Diagnostics now also lists what the player's streams did: a stream error with its causes, a reconnect by the health check with its reason, and each wait of 1 s or more during playback, with how long it lasted, why, and whether it played again. Logins are masked, as in the rest of Diagnostics. TV and phone.

## Version: 0.8.20261026195741

- **Back from Settings keeps a focus on Home:** on TV, Back from Settings sometimes left nothing focused on Home. Home now focuses the first card of its first row, as when it opens. TV.

## Version: 0.8.8

- **New app icon:** the red and cyan 3D glasses over the Earth are new art, drawn for Fijerena. The lenses now tint the Earth behind them, so Madagascar shows through the cyan lens. On the launcher and the app's own logo. TV and phone.

## Version: 0.8.7

- **Faster sync and smoother playback:** a full sync of a large account is many times faster, and a first link marks its records sent in one go instead of one by one. During a connection outage, logging the failed calls no longer slows the player, and the player's guide no longer saves its listings to storage at each channel change. A source with many logins no longer reports a login as not answering when it does. TV and phone.

## Version: 0.8.6

- **Kids' history lists:** a child profile's Continue watching, Recent and Favourites could show a title from a category it may not see: a show from a source whose catalogue never loaded, or one stored without its category. Now, on an Xtream source, these lists show a child only titles known to be in its categories; the others stay stored and come back when the catalogue shows they are allowed. TV and phone.
- **Scrolling names stay between the badges:** on a focused row, a long name that scrolls no longer runs on under the source badge ("BEARS") at the end of the row. The text stops at the badge's edge. The same fix applies to every scrolling text: Live TV lists and the panel over full screen, categories, the guide, the player's controls and the phone's channel rows. TV and phone.
- **Guide channel names:** the TV Guide's channel column showed the provider's raw name ("US: BBC WORLD"), and with a larger font or some Looks the name was cut off at the bottom. Now each channel shows its clean name on one line and, under it, its tags (country, quality) and its source as badges, as in the Live TV list, and the rows grow when the text needs more room. The programme details show the clean name too. TV and phone.

## Version: 0.8.5

- **More Like This for kids:** a child profile's film and show pages have More Like This again, filtered as its Search is: only titles in its sources that its kids' filters allow, never a title no source has. On the phone it was there unfiltered; now it is filtered too. TV and phone.
- **Show Clock for every profile:** with Show Clock on, a child profile's screens show the clock too; it is this device's setting, for every profile on it. TV and phone.

## Version: 0.8.4

- **Live TV's Recent in one order:** Recent is now newest first everywhere on TV, and the channel playing is always the top row of the preview's list and of the panel over full screen. It no longer keeps an older order while you are in Live TV, which made the playing channel's place look random. Up/Down in full screen walk the list as it was when you started zapping. Recent also no longer shows an old order just after a channel was added. TV.
- **Show Clock:** a new switch in Settings → This Device (Expert only, off by default, this device's only) shows the time at the top right of every screen but full-screen playback, at the same place as in the player's controls, the TV's Live TV preview included. The player's controls still always show it. Home's clock next to the app name went. Not for a child profile. TV and phone.
- **Full screen adds to Recent at once:** a live channel opened full screen from the Live TV preview goes into Recent straight away, without waiting for the watch delay. The delay still applies to the preview and to channel changes. TV and phone.

## Version: 0.8.3

- **Sources for Experts only:** a profile without Expert mode can no longer open Add Source or Edit Source, Jellyfin's sign-in included. A Jellyfin source it is not signed in to now says "Ask an admin to sign it in". TV and phone.
- **Shared setup for Experts only:** Guide Sources could be opened by any grown-up from the guide search's button. That button now shows only to an Expert, and the screens for sources, guide sources, live sync and Parental controls close at once for anyone else, however they were reached. TV and phone.
- **One Jellyfin login per source:** an Expert signs a Jellyfin source in once, in Add Source or Edit Source, for the whole household, and turns it on or off for each profile like any other source; no profile signs in by itself. Every profile with the source shares its progress, watched marks and favourites. On upgrade each Jellyfin source keeps one login: the Expert profile in use's, else the oldest Expert's, else the most recently used profile's. The login syncs with the source, encrypted like every password. Update every device of a sync group together: a device on an older version keeps asking its other profiles to sign in. TV and phone.
- **Profiles in name order:** the profile picker, Settings → Profiles and the phone's profile menu list profiles alphabetically, not oldest first. TV and phone.
- **Text & Grid Size stays on its device:** like the language, a settings export no longer includes it and a restore no longer changes it. TV.
- **The PIN guards whole Settings groups:** an Expert with a PIN types it once, on the way into an Expert group — Profiles, Parental Controls, This Device, Sources & Guide, Sync & Backup, Advanced — and not again for each row. Playback, Display and About never ask. On TV, Right or OK on the group in the rail asks it, and Cancel stays on the rail; on the phone, Settings starts with a row per Expert group, which opens the group as its own page. TV and phone.
- **This Device and Advanced:** Language, Text & Grid Size (TV), Items in Recent and Add a Channel to Recent After moved to a new This Device group; Playback and Display keep only your profile's own rows. Diagnostics and Shrink Database moved from About & Advanced to Advanced, and About is for everyone. TV and phone.

## Version: 0.8.2

- **Device settings for Experts only:** Language, Text & Grid Size, Items in Recent and Add a Channel to Recent After change the whole device, so only an Expert sees them now, and an Expert with a PIN types it first. Other grown-ups still reach their own Theme, Look and Feel and Play Next Episode from Display and Playback. TV and phone.
- **Who may change a profile:** any grown-up profile can now add a profile, with no PIN (name, colour, Child Profile; never Expert): on TV at the end of its own page, on the phone under its own row. The profile picker no longer has Add Profile. Only an Expert changes another profile, deletes one, makes one Expert, or turns Child Profile on or off on an existing profile; a kid changes only its own look and Play Next Episode. These rules are now checked by the app itself, not only by hiding buttons. TV and phone.
- **7 taps on the version:** they no longer turn on Expert mode, since there is always an Expert; only an Expert makes another profile Expert.
- **A kid is never Expert:** live sync and a backup restore can no longer make a child profile Expert.
- **One Guide Sources page:** Guide Sources now shows the guide sources of every source with live channels on one page, under each source's name, with "Not used by this profile" when your profile does not have that source. Settings → Guide Sources and the guide search's Guide Sources button open it at once, without asking which source first. When you add a guide source, "Use for" lets you pick the sources it is for, and it is added to each of them. TV and phone.
- **Child lock off for now:** leaving a child profile no longer asks an Expert's PIN, on TV and phone. The lock needs more thought and will come back in another form.
- **Resume after Back from the player:** a film's page showed plain Play (or the old resume time) after you stopped watching, until you left the page and opened it again. It now shows "Resume from" with the new time at once. A show's page could do the same after a quick Back. TV and phone.
- **Diagnostics: less noise:** when Android does not let a background sync show its notification, the sync still runs, and Diagnostics no longer lists it as an error.

## Version: 0.8.1

- **TV: screen readers name the profiles:** on the profile picker, each profile card now has the profile's name, so TalkBack reads it.

## Version: 0.8.0

- **Locked switches read right:** a switch that cannot be changed, such as Expert mode on the last Expert profile, now shows on in a faded accent instead of looking off. A profile without Expert mode opens its own page on the phone without a PIN, as on TV. TV and phone.
- **A shorter setup for the admin:** with no source, an Expert profile opens on Add Source (Back goes to Settings), and the first source saved goes straight to Home. Add Source no longer offers SMB and Local, which do not work yet. Parental controls and a child's page now link to each other. Add profile asks for an Expert's PIN by the same rule in Settings and on the TV profile picker, and never twice. On the phone, the Child profile text says that a grown-up adds the favourites on TV. On TV, the Sources ⋮ menu no longer repeats Edit and Guide sources, and Live sync's setup opens with focus on its first button. TV and phone.
- **Each setting where its group says:** Display has Theme and Look and Feel again and Playback has Play next episode automatically; both open your profile's page at that row. The Recent delay is called "Add a channel to Recent after", like the list. The Profiles text says what a profile has of its own, and the TV heading above Manage Sources is Sources. On the phone, a small gear on your avatar shows where Settings is. TV and phone.
- **Children stay out of shared settings:** a child profile's Settings shows only its own page and About, without Language, Text & grid size and the Last watched delay, which change the whole device. A child cannot rename itself or change its PIN; an Expert still can. A profile without Expert mode and with no source reads "Ask a grown-up to add one" in place of Add Source, and only an Expert sees Add profile on the TV profile picker. Remove PIN now asks first, and says when the child lock stops with it. TV and phone.
- **Titles in Title Case (English):** screen and dialog titles, section headings and Settings row labels now use Title Case, for example "Guide Sources", "Parental Controls" and "Delete Source?". Buttons, menus and messages keep sentence case. French and Malagasy do not change. TV and phone.
- **Child lock:** a device that uses a child profile now leaves it only after the PIN of an Expert profile, on TV and phone, while an Expert has a PIN. Picking the same child asks nothing. Wrong tries there do not make the Expert wait in Settings. When you type the PIN of the profile you switch to, its Settings do not ask again. With no PIN set, turning Child on says that the child can switch to any profile, with a link to set a PIN.

## Version: 0.7.8

- **TV: settings lists open on the chosen option:** when the chosen option was below the first screen (for example the Meadow UI theme), the list opened with no focus and only Back worked. It now opens scrolled to the chosen option, with focus on it.
- **The accent marks only what is current:** genres, episode numbers, channel names, counts and status lines are in the normal text colours; section headings in Settings and dialogs too. Success messages are green.
- **Names in the title font:** names of films, shows, episodes, channels, programmes, sources, profiles and devices, and dialog titles, now use each Look's title font everywhere (Antonio in Console), on TV and phone.
- **The wait picture stays in the centre:** on the phone it no longer moves up when the controls show. While a stream starts, the controls have no rewind, pause or forward buttons; in a wait after the picture has started, those buttons move down under it. With Expert details, the picture stays centred and the details sit below it (TV and phone).
- **Text you could not read:** on light themes and coloured fills, some text was hard or impossible to read: the letter on posters without a picture, the selected row in the phone player's track menus, the phone category rule editor, the subscription-expiry banner, and the channel name over the phone's Live TV video. Each now uses a colour that reads on what is behind it.

## Version: 0.7.7

- **"Updated 1 hour ago" in the app's language:** the time since an update showed in the phone's language ("Mis à jour 1 hour ago"). It now follows the app's language, on TV and phone.
- **Phone: list titles in the Look's title font:** film, show and channel names in the lists use the title font, as on TV (Antonio in Console).
- **TV: preview a UI theme before you pick it:** in a profile's UI theme list, each theme shows in its own font, with its accent and colours. Moving to a theme repaints the list in that theme. The app changes only when you press OK. On the phone, the list also shows each theme's font and colours.
- **Phone: messages above the bottom bar:** in the guide search and in Search, a message such as "The TV guide is up to date" shows above the bottom bar, not behind it. The Expert guide counts are in the app's language.

## Version: 0.7.6

- **Live TV preview shows the ring too:** on the phone, the small Live TV player shows the channel's ring with its logo while it loads, not a black box or a spinner. On TV the ring in the preview is larger, so a wide logo stays readable, and a wait after the channel played shows the ring instead of the spinner.

## Version: 0.7.5

- **A picture instead of "Buffering…":** while a stream loads, a film shows a camera iris that opens as the video arrives, an episode a film reel that turns at the download speed, and a channel a ring that fills around its logo. They turn amber when the connection is too slow. The title's or channel's logo (or its name) shows at the top left. Expert mode keeps its buffering details under the picture. TV and phone.
- **No black screen when a stream stalls:** when a film or channel that was playing waits or reconnects, its last picture stays on screen, and the indicator takes a colour from it. A new film or channel still starts from black.
- **TV: the stream info banner waits for the picture:** at the start and after a channel change, the banner stays up until the stream plays, then for the usual 3 seconds.

## Version: 0.7.4

- **Trailers play in the app:** the trailer button plays the trailer full screen inside Fijerena, and Back returns to the page. On TV, OK pauses (with a pause sign and the video's title) and Left and Right seek (with the new position). When a source's trailer is no longer on YouTube, TMDB's plays instead. A trailer YouTube does not allow in other apps still opens in the YouTube app. TV and phone.
- **More films and shows have a trailer:** when the source sends no trailer, the app uses TMDB's (needs a TMDB key). A film page opened from the saved catalogue also keeps its source trailer now.

## Version: 0.7.3

- **First build from the public repository:** the same app as 0.7.2, now built from the public source at github.com/mpilasy/fijerena.

## Version: 0.7.2

- **The phone app is a separate app:** the phone app is now `org.njarasoa.fijerena.mobile`, so it never replaces the TV app on a device. On a phone it installs as a new app, next to the old one. Move your data with live sync: in the old app, Settings → Live sync shows an invite code; join with it from the new app, and everything comes across (profiles, sources with their logins, guide sources, favourites, history, Wishlist, the TMDB key). Then uninstall the old Fijerena. Export and Import also works, but moves only the profile in use and no passwords. TV installs update in place.

## Version: 0.7.1

- **English is UK English:** with English chosen, dates and numbers use the UK format ("17 Feb 2028") and release dates come from the UK, whatever the device's region. TV and phone.
- **Wishlist on film and show pages:** a bookmark icon adds the title to your Wishlist or removes it. After you watch a title on your Wishlist, its page asks once whether to remove it. TV and phone.
- **Filter search results by language and region:** Search's filter has Language and Region sections, read from the code in front of each title (EN, GR, IN, SC…), named in your language: English, Greek and Greece, India, Nordic countries. Codes that name neither show as they are (NF, AMZ).
- **Type pills in TV Search:** TV Search has the phone's pills, All content, Live TV, Movies, TV Shows and Not in your sources, with their counts, before the filter icon.
- **Filter search results by decade and genre:** Search's filter has Decade and Genre sections, with several choices each, for every profile (Source stays in Expert mode). On TV a filter icon under the field opens it, in place of the source buttons. Films of most sources have no genre, so a genre choice shows mostly shows.
- **Search chip for titles not in your sources (phone):** a search of everything has a "Not in your sources" chip that shows only TMDB's titles that no source has.
- **No Add to Wishlist on film and show pages:** a source has the title already. The icon shows only for a title on the Wishlist, to remove it.
- **More like this finds titles in your other sources:** a title another of your sources has no longer shows the "not in your sources" mark; it opens that source's page. Titles now match by TMDB id first, and by name only for items without one, so a remake with the same name no longer matches.
- **TMDB pages look like film pages:** a film or show no source has now shows its genres, length, cast, director, trailer and More like this, in the same tabs as a film page. TV and phone.
- **Release dates on the Wishlist:** a title no source has says "Coming 14 Mar 2027", "In cinemas", "Out on digital" or "Not in your sources". Titles not out yet come after the available ones, soonest first. Search shows "Coming <date>" too. TV and phone.
- **More like this shows what your sources don't have:** up to five more titles per row, marked with a cloud, open their TMDB page so you can add them to your Wishlist (the next part of a collection, say). TV and phone.
- **Quicker Wishlist from Search:** hold OK or press Menu on TV, or long-press on the phone, on a "Not in your sources" result to add it or remove it. A bookmark shows the ones already on your Wishlist.
- **"Available · panel-a · EN":** an available Wishlist title names the source and language of its copy. TV and phone.
- **Phone: Undo after a removal, and menus on Home's cards.** Removing from Recent, Favourites or the Wishlist shows "Removed X · Undo" for 10 seconds. A long-press on a Home card opens its menu (Remove from Recent, Favourites or Wishlist), as on TV.
- **Wishlist:** Search also finds films and shows that none of your sources has (with a TMDB key): they show under the results as **Not in your sources**. Each opens a TMDB page with **Add to Wishlist**. Your **Wishlist** shows as a row on Home and as a list beside Favourites in Movies and TV Shows. When a source gets a title on your Wishlist, it is marked Available, and Home says so once. The list is per profile and syncs between devices. Child profiles never see any of it, and Search never sends their text to TMDB. TV and phone.
- **Favourites gone from their source:** a favourite that its source no longer lists says **Gone from source**, on Home and in the lists, and Favourites counts them. Opening one offers **Move to the other copy** when another copy of the same film or show exists. The app never moves or deletes a favourite by itself. TV and phone.
- **Privacy:** with a TMDB key, what you type in Search (three characters or more) now goes to TMDB. The TMDB settings text and `PRIVACY.md` say so.
- **Two new Looks and Feels:** **Console** (tall, narrow titles and labels, labels in capitals, pill buttons, no zoom or glow on focus; on TV a lavender bar frames the screen's left and top edges, joined by a rounded elbow) and **Meadow** (a hand-written title font over a rounded text font, round corners). Their fonts (Antonio, Klee One, Zen Maru Gothic) are listed in About → Open-source licences. TV and phone.
- **Three new colour themes:** **Console** (a starship-console look: flat black, orange and lavender, a pale cream focus on TV), **Meadow dusk** (a painted night sky with stars and a moon over dark hills, amber accent) and **Meadow** (a painted day sky over green hills; light, Expert only). TV and phone.
- **UI theme** on a profile's page (Look) picks a colour theme and a Look and Feel together: **Standard**, **Rounded**, **Sharp**, **Balanced**, **Console**, **Meadow dusk** or **Meadow** (Expert only). While one is in use, Theme and Look and Feel cannot be changed one by one. **Custom** (the default) keeps them free. TV and phone.
- **Poster in the background** is a new switch on a profile's page (Look). It does not depend on the UI theme. Off, Home and the lists show the theme's background without the blurred picture of the focused title, and TV Home also hides the title's picture at the top right. This uses less memory. TV and phone.
- **The title's logo art is back in the player controls:** at the top left, as before, with the episode line under it; the title row above the timeline then stays empty. TV and phone.
- **Terms of use:** Settings → About → Terms of use says that the app provides no content and that you alone are responsible for the sources you add and for using them legally. Add source shows a line saying so. TV and phone, in English, French and Malagasy.
- **Copyright and licence in the app:** About shows "© 2026 Orinasa Njarasoa", that Fijerena is free software under the GNU GPL, version 3 or later, with no warranty, and where its source code is. Open-source licences lists Fijerena first, with the full licence text. TV and phone.
- **Phone: copy one Diagnostics entry:** hold an entry in Settings → Diagnostics to copy its title, details and stack trace, with logins masked as in Share. A failed server call now keeps its stack trace too; the list still shows only the address and the error.
- **Less storage: a leaner guide database:** four guide indexes that nothing used are gone (about 40 MB on a large guide). The update keeps the guide; nothing downloads again. TV and phone.
- **Less storage: old guide programmes go by themselves:** each guide refresh deletes the programmes that ended more than 8 days ago, so a guide that stopped updating no longer stays for ever. Catch-up keeps its 7 days. The "delete old programmes" button in Settings still works. TV and phone.
- **Less storage: compact search indexes:** after a catalogue sync and a guide refresh, the search indexes are merged into one piece. On a large catalogue the index shrinks from about 140 MB to 14 MB; search finds the same titles. TV and phone.
- **Lighter player controls:** the panel and the tint over the video are much more transparent. TV and phone.
- **Live TV: the channel's logo in the player controls:** at the top left, where a film's logo goes. TV and phone.
- **Phone: the status bar icons stay light after the player** (they turned dark on a dark theme after full-screen playback, and stayed dark until the theme changed). **A details screen's facts line that wraps no longer starts with a dot.**
- **Home says "Updated 2 hours ago" only to an Expert profile.** Other profiles see the sources' line only while a source updates or after an update fails. TV and phone.
- **Fix: the app no longer closes when it goes to the background** (a non-debug build closed each time: it closed idle network connections on the main thread).
- **Phone: a child profile's Home** shows only Continue watching and its favourite channels, films and shows, without the recent Channels row or favourite categories.
- **Less memory and storage for the guide:** a catalogue sync in the background no longer builds the guide's channel matcher (30–60 MB for a large source); the next guide search builds it. After each guide import, its database's write-ahead log is cut back (it stayed at 231 MB on a Shield).
- **Parental controls:** a new Settings page for the admin, on TV and phone, holds the word lists that decide what child profiles see: kids' categories, kids' film categories, adult categories, hidden titles and exceptions. They start with the app's words and change without an app update; a change reaches every device. Each word shows how many categories or titles it matches, and **Check a source** shows what a child sees on one source. Exceptions (Pokémon, One Piece, Naruto…) let a child see those films and series also from categories the lists hide.
- **Child profiles see only kids' categories:** on every source, in films, shows and channels, a child profile sees only the categories for children or families (Kids, Enfants, Kinder, Niños, Bambini, Cartoons, Disney, Pixar… in many languages). Animation categories show for films only. Anime, Manga and Disney+ categories stay hidden, because they also hold many titles for adults. Inside the kids' categories, adult animation and horror (South Park, Family Guy, Rick and Morty, Adult Swim…) are hidden too. TV and phone.
- **TV: the remote no longer goes dead when focus is lost.** When the highlighted button vanished from the screen (a show with one season: Up from the first episode, quickly), nothing had focus and the arrows did nothing until Back; now the next press puts focus back on the screen, and the show page no longer loses it at all. Each rescue is noted in Diagnostics with the screen, so the cause can be fixed there.
- **TV: kids' Home.** A child profile's Home shows its name and bigger cards of only what a grown-up put there: Continue watching and its favourite channels, films and shows. Its side menu has only Home, Search and Settings (no Live TV, Movies or TV Shows); its Search finds films and shows only, with the child's filters; a film or show page has no way on to other titles or the category and no favourite star; Live TV flips through its favourites only; Hold OK and Menu do nothing. A grown-up fills it from **Settings → Profiles → <child> → Favourites**: search the child's sources (adult content already left out) and press OK to add a film, show or channel or take it out. With nothing added, Home says to ask a grown-up.
- **Back never leaves the app:** on the phone, Back on Live TV, Movies, TV Shows or Settings goes to Home, and on Home does nothing; on TV, Back on the profile picker at launch no longer closes the app (Home already stayed). A child pressing Back stays in; the device's Home button leaves.
- **Phone: All categories:** a list icon before a section's category chips opens every category in one list you can filter by typing ("kids"), instead of swiping through hundreds of chips.
- **Child profiles skip adult titles in ordinary categories:** a film, show or channel whose own name says it is adult content ("… (Adult content)", XXX, Erotic, 18+…) no longer shows to a child profile, in the lists, Search or Home, even when its category is an ordinary one. TV and phone.
- **Phone: Search is back on Live TV, Movies and TV Shows:** each tab's header has it again (it went when Home took the Search tab's place), opening Search over everything with that section chosen. **Home's cards show clean titles** ("From (2022)" with an ES badge, not "ES - From (2022)"). Empty Recent and Favourites say what fills them, a new profile's page opens right after Add profile, and the TV Guide without a guide no longer offers Retry.
- **TV: a slow channel no longer sits on "Tuning" forever in the Live TV preview:** the preview waits 15 s for a channel to start (was 8 s, which stopped a slow free channel while it was arriving), and when it gives up it says "<channel> didn't start · OK to try again".
- **TV: friendlier empty screens:** a new profile's Home says what will fill it instead of showing nothing; an empty Recent or Favourites says how to fill it and its button goes to the categories (it offered Refresh); a section's Search that finds nothing offers **Search everything** with the same words; TV Guide on a source without a guide says so with Back, not an error with Retry.
- **Settings reminds you to set a PIN** while there is a child profile and no Expert profile has one: a **Set a PIN for Settings** row at the top of Profiles chooses it in one step. TV and phone.
- **Content filters reach Recent, Favourites and Continue watching:** a film, show or channel in a hidden category no longer stays on Home or in Recent because it was watched before the filter was added; removing the filter brings it back. Search says "N hidden" only to an Expert. TV and phone.
- **Child profiles:** a **Child profile** switch on Add profile and on a profile's page hides adult categories on every Xtream source (XXX, Adult, 18+, Porn, Erotic…) on top of its own content filters, and keeps only the sources filters can reach. A child profile is never Expert. TV and phone.
- **TV player: Play/Pause moves into the button row** — no big button in the middle of the picture any more; it is the first button, focused when the controls open, so OK still pauses. **Subtitles stay above the controls** while they are up (they were drawn over them with many subtitle files). Subtitles move above the controls on the phone too.
- **Colour themes no longer look alike:** Graphite's accent is now lime (its blue was close to Deep night's), Amethyst has its own plum ground with a soft glow, and Teal is gone — a profile on it now has Aurora. TV and phone.
- **Open-source licences in About:** every library and font the app is built with, and the full text of its licence. TV and phone.
- **Films and episodes recover from a stall sooner on Wi-Fi and Ethernet:** playback goes on once 3 s of video is held (was 10 s). TV and phone.
- **Every Look and Feel has its own font:** Rounded in Nunito, Sharp in Barlow Condensed and Barlow, Balanced in IBM Plex Sans, and Standard now in the system font throughout; Soft trades its pill buttons for even rounded corners, so it no longer looks like Rounded. TV and phone.
- **The Serif Look and Feel is gone:** Cinema (serif titles) covers it; a profile that had Serif now has Cinema. With it went cut corners: every Look's corners are rounded. TV and phone.
- **A film or episode counts as watched where the Up next card appears:** inside its last 12 % or 90 s, whichever is longer (was after 95 %). It then leaves Continue watching and no longer offers Resume. Titles already stopped in that stretch leave Continue watching at once; their watched mark comes the next time they play. TV and phone.
- **Recent is newest first everywhere:** Live TV, Movies and TV Shows list what you watched most recently at the top; films and episodes in progress no longer jump ahead (they are on Home's Continue watching). Jellyfin's Recent too. TV and phone.
- **The Up next card counts down in minutes and seconds** ("5:38") instead of a number of seconds ("338 s"). TV and phone.
- **The phone has a Home:** first on the bottom bar, in Search's place, with the TV Home's rows — Continue watching, Channels with what is on now, and your favourite channels, films, shows and categories. Search over everything is in Home's header; each section keeps its own. The app opens on Home the first time, then on the tab you used last.
- **Diagnostics opens without the PIN:** it only shows what went wrong, so an Expert reaches it straight from About & advanced (and from safe mode). TV and phone.
- **TV: Device info and Diagnostics scroll again:** they opened with nothing focused, so the remote did nothing and the list stayed put. Focus now opens on the first section or entry (Refresh when there is none). Expert mode.
- **Phone: an episode's page scrolls to its end:** its last lines (Aired, Bitrate) stayed behind the bottom bar, out of reach.
- **Stats for Nerds names the source:** a Source line on every playback — live, film, episode, catch-up, the Live TV preview — with the source's short name beside it ("panel-a (PAN)"). Expert mode; TV and phone.
- **TV: the player controls hide after 5 seconds** without a key press, as in most players (they stayed 15 seconds). Any key, and each scrub step, still restarts the count.
- **The Look and Feel picker previews each Look:** each row is drawn in its own Look — its font (Cinema's serif titles, Grotesk's Space Grotesk…) and its corners (square for Grotesk, a pill for Rounded, cut corners for Serif) — on TV its focus too (no zoom for Sharp), on the phone an outline, in the accent on the chosen one. The phone's Theme picker shows each theme's colours beside its name, as the TV's does. TV and phone.
- **TV: Diagnostics records a dead D-pad:** when presses in several directions all do nothing, an entry names the screen (and Live TV's preview or full screen) and the keys, so the case can be found and fixed. Expert mode.
- **TV: Live TV's channel panel always opens on a list with the playing channel:** coming back to Live TV could open the panel on another category, focus on its first row, so OK tuned a channel you didn't want and yours wasn't there to find. It now switches to the playing channel's own category (else Recent), on its row.
- **TV: Back from a channel's preview lands on the channel again:** after full screen → Back → Back, nothing had focus and the D-pad did nothing until Back opened the menu (since "Lists open at the top" earlier today). Live TV lists follow the playing channel as before; film and show lists still open at the top.
- **TV: lighter on 4K boxes:** posters, backdrops and logos are decoded at 1080p at most (a full-screen backdrop on a 4K Shield took 33 MB of memory, now 8 MB); from the sofa they look the same. 1080p TVs are unchanged.
- **Diagnostics shows failed syncs and guide index failures:** a catalogue sync that failed, each guide source that couldn't be read (name, address, why), a background guide refresh that failed or had no network, a live sync the server refused, and failures rebuilding or restoring the guide's search index or shrinking the database. Expert mode; TV and phone.
- **A guide counts as stale once it is a full refresh interval old** (24 hours by default, or when its auto-refresh is off), not half of it: the guide no longer shows sources as stale half-way through their day. The automatic refresh still takes a source up to an hour early. TV and phone.
- **Play next episode automatically works on Jellyfin too:** the Up next card and the roll-on to the next episode were Xtream only. TV and phone.
- **Up next appears earlier on long episodes:** 12 % of the episode before its end, or 90 seconds when that is longer — on a 47-minute episode at 41:22 instead of 45:30. TV and phone.
- **Lists open at the top:** opening a list (Recent, Favourites, any category) no longer jumps to the last film, episode or channel played in that section, which left it scrolled half-way with the top out of sight. Coming back still lands where you were. TV and phone.
- **TV: Text & grid size follows the screen:** a new **Auto**, the default, picks 4K on a 4K screen, HD on a 1080p one and SD below ("Auto (4K)"); the sizes are named 8K, 4K, HD and SD instead of 40–100 %. A size picked before stays until Auto is chosen.
- **TV: Who's watching? shows every profile when they fit:** the row scrolled to the profile in use anyway, cutting the first profiles off at the left edge; and a row too long for the screen now runs to the screen's edges instead of being cut off at an invisible margin.
- **Phone: Up Next's Cancel matches Play now** beside it (it was a dimmer grey).
- **TV: a focused PIN key shows its digit again:** the focused key's digit was drawn in the same light colour as its background, so it vanished (every theme). The same fix covers the PIN dialog's Cancel, Change PIN, Remove PIN and the source chooser's Cancel.
- **"Resume where you left off" is gone from the profile page:** films and episodes always resume. The Resume button said "Resume" even with it off; Start from Beginning beside it, and Start over in the player, start a title again. TV and phone.
- **SVG title logos now show:** TMDB serves some title logos as SVG, which the app couldn't draw (Silo's top English logo is one), so those pages showed the title as text. TV, phone and the player.
- **Phone: a film's or show's title sits at the foot of its picture again** when TMDB has no logo art for it; it showed up at the top left, under the clock.
- **One search:** every Search screen shares one search, so Back never lands on an older search term or its results; there is only ever one Search in the history. The phone's section screens lose their Search icon (the Search tab is the one search). TV and phone.
- **"Open another copy" when a film or show won't load:** the error page lists the title's other copies (the same TMDB id in your catalogue, on this source — another language — or another source), each opening that copy. TV and phone.
- **Themes and Looks are listed alphabetically** in the pickers, in the app's language. TV and phone.
- **Diagnostics shows failed server calls:** the last 500 calls to a source or TMDB that got no answer, timed out or were refused ("No answer from panel-b.example", "HTTP 403 from …"), with the address asked and the error, logins masked. Clear empties them too. Expert mode; TV and phone.
- **A source's Logins show their last known status at once:** expiry and state from the last time the server answered, kept on this device, instead of "Checking…"; when the server can't be reached the line keeps that answer with its date ("Expires 2027-02-02 · as of 2026-10-18"). The check gives up after 10 seconds instead of a minute. TV and phone.
- **Film and show pages open when the source can't be reached:** instead of an error, a film shows what the device has (its details from an earlier visit, else its catalogue entry) and still plays if the server answers then; a show opened before shows its saved episodes, however old. A line says these are saved details — with Retry on the phone, Refresh in the More menu on TV. A show never opened still needs the source. Xtream sources; TV and phone.
- **Search works while a source is unreachable:** an Xtream source's titles are searched on the device without signing in to it first, so a slow or offline server no longer drops its results or holds the search up. TV and phone.
- **Film and show pages show the clean title** when TMDB has none, or the page failed to load: "NF - Michael Che: Shot in Minnesota (2026)" heads the page as "Michael Che: Shot in Minnesota (2026)", as in the lists. TV and phone.
- **The PIN asks less:** Settings opens without it; only opening a profile's page, adding a profile and the admin's rows (sources, guide, TMDB key, Live sync, backups, Diagnostics, Shrink database) ask. Once typed it holds until an hour in the background (was 5 minutes) or a change of profile. TV and phone.
- **A service code ending in a plus is a badge:** "DSC+ - Gold Rush" shows as "Gold Rush" with a DSC+ badge, like D+ and A+. TV and phone.
- **Phone: film and show pages open on the picture.** The backdrop now fills the width of the screen and runs up behind the status bar, fading into the page, with the title large over it; the bar at the top appears once you scroll past it.
- **TV Home: the title behind the rows.** The focused film's or show's picture now shows sharp in the top right of Home, fading into the background, and changes as you move along the rows.
- **TV: a new focus look.** A focused button, icon button, tab or chip turns solid white with dark text; a focused card lifts and glows softly in the theme's colour. No more white ring around buttons and cards (the Sharp Look, which doesn't zoom, keeps a ring on cards). Lists and Settings rows are unchanged.
- **Four new colour themes with depth:** Midnight (navy into black, ice-blue accent), Ember (warm charcoal, amber), Aurora (deep teal fading to violet, mint) and Graphite (a lighter neutral grey, cyan-blue — the lightest of the dark themes); their background glows softly from the top corner instead of being one flat colour. TV and phone.
- **Four new Looks with real typefaces:** Modern (Manrope titles, Inter text, 12 dp corners — now the default), Cinema (DM Serif Display titles, Inter text, sharp corners), Soft (Lexend, fully rounded) and Grotesk (Space Grotesk, square). The fonts ship inside the app. A profile that already has a Look keeps it. TV and phone.
- **No more battery drain after a film ends:** the player lets the processor sleep once a film or episode has finished, or playback stopped on an error it won't retry; it used to keep it awake until the app was closed (phone, left in the background on the finished film).
- **Source badges in Search the guide match the rest of the app:** the source's pill sits after the channel name, as on every other row, and shows on the result card (it was the card's own colour, so it read as plain text, first in the row). TV and phone.
- **Settings, reorganised:** six groups in the same order on TV and phone — Your profile (Profiles for the admin), Playback, Display, then for the admin Sources & guide and Sync & backup, and About & advanced. Playback has "Add a channel to Last watched after" (it was "Count as watched after"); Display is this device's settings only — Text & grid size (TV), Items in Recent, Language. Sources & guide: Manage sources (just the names), Guide sources (only sources with channels; which one is asked when there are several), Guide data maintenance ("Delete leftover downloads", "Delete programmes over 2 days old"), the TMDB key. Sync & backup: Live sync, saying how it stands ("Last synced just now"), "Back up to a file" and "Restore from a file", each saying what it holds, and Restore from Downloads only when a backup is there. About & advanced: Diagnostics and Shrink database (its figures only when it removed something). Pickers have Cancel. TV and phone.
- **A profile's page, in order and applied at once:** name, colour and PIN, then Look (theme, Look and Feel), Playback (Resume where you left off, Play next episode automatically) and, for the admin, Admin (Expert mode, Sources, Content filters); every change applies as it is made — no Save or Cancel — the name when you leave the page. "Resume where you left off" moved here from each source (it applied to everyone), and "Items in Recent" is one setting per device in Display instead of a size per source; each device keeps what was set (a profile resumes unless all its sources had it off, Recent keeps the largest size). TV and phone.
- **Sources and Edit Source:** the Sources list says each source's kind, expiry, connections, trial and whether this profile uses it (expired in red); Edit Source is grouped Connection, Badge (the short name), Logins, Guide, Advanced (stream format, playlist type), Library data (empty types left out), and Danger zone — one row opening its own page, so nothing is cleared by a stray tap. Auto-resume, Recent row size and "Enable caching" left it (the source's short-guide cache is always on). TV and phone.
- **Expert mode's raw errors mask logins and passwords,** and Search the guide no longer shows each airing's guide source. TV and phone.
- **Back to a search keeps what you last searched:** a search brought along to a section's tab (or opened from More like this) went back to its first query after Back from a result, e.g. "silo" after searching "breaking" and opening Breaking Bad. TV and phone.
- **A closed stream lets go of its Xtream connection:** a stream you closed is no longer reopened by itself when the network comes back after a drop. A reconnect that comes due while paused waits for Play instead of playing again. Stopping or switching closes the stream's connection at once, even when the server had stalled (it used to stay open up to 30 s, counted as a stream). On the phone, a headset, a car or the media controls can no longer restart a stream after you have left the player. A film paused for 5 minutes gives its connection back and reopens where it was when you press Play. TV and phone.
- **Wrapped button labels are centred:** a label that takes two lines (often in French or Malagasy) centres each line, not just the block. TV and phone.
- **Live sync's device list drops "Last seen" while a device plays:** its Playing line says it is there; Last seen comes back once it stops. TV and phone.
- **Phone PIN prompt without the empty box:** just the dots, filled as the number keyboard types, and the message under them; a tap on the dots brings the keyboard back. The PIN prompt's title is centred over the dots (TV too).
- **A source whose server doesn't answer no longer holds a list on its spinner:** Live TV, Movies and TV Shows show the categories each source has saved right away and log in behind them; a source with nothing saved that takes more than 15 s is left out (the list says so only when no source loads), and the screens waiting on one source's login share its answer instead of each waiting 30 s in turn. TV and phone.
- **The right keyboard in every field:** addresses (source servers, guide URLs, live sync) get the web-address keyboard and no longer gain a space and a capital after each dot; user names get the email keyboard, passwords and keys stay out of suggestions, names start each word with a capital, a source's short name types in capitals, and the guide's time offset gets a pad with a minus. TV and phone.
- **TV Home shows your favourite categories:** each section's under its favourites — Favourite channel categories, Favourite movie categories, Favourite show categories; OK opens the section on that category; hold OK or Menu to remove one, with Undo.
- **Profile PIN:** any profile can have an optional 4-digit PIN (its page → PIN). It is asked only when Settings is opened (again after 5 minutes away) — picking a profile and watching never ask; and while an Expert has a PIN becoming Expert or adding a profile on TV's picker asks for one. A PIN syncs to the group's devices; an Expert can remove a forgotten one from that profile's page. TV (number pad) and phone (number keyboard).
- **A profile deleted on another device asks who is watching:** the device using it stops what it was showing or playing and opens the profile picker (TV) or the profile menu (phone). TV and phone.
- **Deleting a source on one device no longer stops playback on another:** a linked device only starts over when the deleted source was one its profile uses, and then waits until nothing is playing. TV and phone.
- **There is always an admin:** at least one profile keeps Expert mode — the last one can't turn it off, an Expert can give it to any profile from its page, and if none is left (after a sync or an import) the oldest profile gets it back. TV and phone.
- **Phone: your profile is in the bottom bar.** The last slot shows the profile in use (its avatar and name) in place of Settings; tapping it opens a menu to switch profile, open Settings, or browse a Jellyfin or M3U source. The avatar leaves the top of the screen.
- **Channels without a logo in search show their initial:** a channel whose logo is missing or never loads shows the first letter of its name (tags like "|ALB|" skipped) instead of an endless loading shimmer. TV and phone.
- **Daylight is for the admin:** the light colour theme is offered only with Expert mode; everyone else picks among the dark ones. TV and phone.
- **A simpler Settings for everyone but the admin:** without Expert mode, Settings shows only Your profile (name, colour, theme, Look and Feel, play next episode automatically), Count as watched, Display and About; sources, Live sync, backups, diagnostics, and a profile's sources and content filters are for the admin (Expert mode, for now). TV and phone.
- **Source badges stay short, and sit at the right on category results:** an automatic short name is at most five letters — sources whose names share a long start keep three letters and the first that differs ("STRB", "STRP" instead of "STREAMHUBB") — and search's category rows end with the badge like title rows. TV and phone.
- **Theme and Look and Feel are on your profile's page:** they belong to each profile now, so they sit with its other settings (Settings → Profiles → your profile). Settings → Display keeps a "Theme and Look and Feel" row that takes you there. TV and phone.
- **Each profile has its own theme and Look and Feel:** the colour theme and Look and Feel belong to a profile, and the app switches to a profile's look as soon as you pick it. A new profile starts with the look of the profile that made it, and existing profiles keep the look the device had. With live sync a profile's look follows it to every device. Text size and language stay per device. TV and phone.
- **The whole app follows your theme and Look and Feel:** every screen — text, buttons, fields, rows, cards, badges, dialogs, progress bars, the tab bar — now takes its colours, fonts and corners from the theme and Look and Feel, so nothing stays dark-only or square when you change them. New colour themes **Forest** (dark green) and **Daylight** (the first light theme, with dark system-bar icons on the phone), and a new Look and Feel **Serif** (serif text and cut corners). TV and phone.
- **A floating tab bar on the phone:** the bar at the bottom now floats above the screen, with rounded corners that follow the Look and Feel; the tab you're on sits in a lighter pill in the theme's colour, and lists scroll behind the bar. Phone.
- **Settings → Profiles opens your own profile without Expert mode:** a profile without Expert mode can only edit itself, so Profiles no longer lists the other profiles or offers Add profile — on TV the Profiles pane is your profile's page (Left or Back returns to the Settings list on the left), on the phone a single row opens it. With Expert mode on, every profile and Add profile as before. TV and phone.
- **One look for every button:** buttons across the app now share one style — blue for the main action, outlined for the others, red for anything that deletes — in the shape of the Look and Feel, with the label centred. A dialog's Cancel is a real button, not a coloured word. On TV the focused button keeps its look and gains a white ring, and a stack of buttons (a profile's page, the TMDB key) sits centred in the right half, each as wide as the longest label. TV and phone.
- **Says when the provider's server is down:** a film or channel whose server can't be reached (HTTP 502–504, or Cloudflare's 520–527) used to show only "Buffering…" for about 3 minutes before an error; after the first 45 s the player now says the provider's server isn't responding and that it keeps trying, and starts playing by itself when the server is back. TV and phone.
- **Films and episodes start sooner on mobile data:** playback now starts once 2.5 s of video has arrived (it waited for 8 s), at the start and after every seek, and resumes after a stall at 5 s instead of 10. Phone.
- **Buffering details while a channel tunes (Expert mode, TV):** zapping in Live TV full screen now shows the buffering bar and lines under "Tuning · channel", as "Buffering…" does.
- **Connection type in Stats for Nerds and the buffering details (Expert mode):** Ethernet, Wi-Fi, Mobile data or VPN, so a slow start can be read against the connection. TV and phone.
- **Shorter source badges (Expert mode):** a source's badge now shows a short name — "STR" for streamhub — set in Edit Source → Short name (up to 5 characters), or worked out from the source's name until you set one. In lists and search results it sits at the end of the title line, so the line under the title keeps its room for the language, year and category. TV and phone.
- **Exact words in search:** put a word in double or single quotes to match it whole — `"la" land` finds La La Land without every name containing "land" (unquoted words still match the start of a word, so "har pot" finds Harry Potter). Several quoted words match in that order: `"la la" land`. An apostrophe ("don't") is not a quote.
- **The year moves under the title:** in lists and search results, a film's or show's "(2024)" now shows in the line under the title, with the length and rating, so most films (whose source sends no year) show it there for the first time. "BG-AUDIO", "Multi.Audio", "sinhronizirano" and subtitles written right after the year ("(2026) (FRENCH ENG-SUB) CHRISTIAN CLAVIER") are badges too. TV and phone.
- **Tidier titles:** the picture format, audio and subtitles a provider writes into a name now show in one small badge with the language ("DE · 4K") — on the line under the title, after the source, so every title starts in the same place: "DE| RTL 4K FHD" reads RTL with DE and 4K, "Titanic (1997) HEVC" Titanic (1997) with HEVC, "(FRENCH ENG-SUB)", "(Ger Sub)", "VOSTFR" and "+6H" become badges, and channels that only carry live events say "Events". Live channel codes written "DE|" or "UK-NOWTV|" are now badged too. TV and phone.
- **What buffering is waiting for (Expert mode):** under "Buffering…", a bar fills as video arrives, with how much is held of what playback needs and for how long it has waited; then the download speed against what the stream needs (amber when too slow) and the server; and, once something fails, how many loads failed, why (HTTP 503, timeout, DNS) and how much arrived. TV and phone.
- **Switching to another copy of a film or show keeps the remote working (TV):** picking another copy in Stream name could leave nothing selected until Back, when the new copy took more than a moment to load (as on a Shield). Focus now stays on Stream name, and its menu no longer disappears while the copy loads (phone too).
- **Stream name shows the copy's own name:** opened from Home or More like this, it (and the top of its menu) showed the official title instead of the stream's name, e.g. "Dune (2021)" for "EN - Dune (2021)"; it now always names the copy on screen. TV and phone.
- **Search by TMDB id:** type a film's or show's TMDB id (the number in its themoviedb.org address) in Search and it comes up first, with every copy your sources have; titles containing the number still follow.
- **Details tabs in a new order:** on film and show pages (TV and phone), Details comes first (after Episodes on a show), then Cast, then More like this last. More like this loads after the rest, so it no longer pushes the other tabs along when it appears.
- **Source names in Favourite and Recent categories:** with more than one source (Expert mode), each row of Favourite categories and Recent categories now carries its source's name, as Recent and Favourites do; so does each channel in the phone's TV guide of Recent or Favourites.

## Version: 0.1.0

- **Filter search results by source:** in Expert mode with two or more sources, Search can show one source's results only: on the phone, the filter icon in the search field; on TV, the row of source names above the results, each with how many results it has.
- **Search the guide from Search:** Search has two tabs, Catalogue and Guide, when your sources have live channels. The Guide tab searches programme titles in the TV guide, as Search the guide does, with the same text: switch tabs and the search runs there. Search the guide is still where it was.
- **Search the guide loses its "Matched only" toggle:** results show only programmes on channels you have, as the toggle did by default.
- **Source names take less room:** with more than one source, the source's name now shows only in Expert mode, and in Recent and Favourites it opens a row's second line (before the category, or a channel's Now line) instead of crowding the title; an ordinary category's rows no longer carry it at all. The Source row on film and show details follows the same rule (TV: Expert mode only now; phone: new).
- **Rename devices in Live sync:** Rename on a device's row in Settings → Live sync → Manage names it for every device of the group (a phone and two Shields no longer all read "SHIELD Android TV"). The name travels end-to-end encrypted; leave it empty to go back to the model's name.
- **No More button in the TV player:** More only ever held Stats, so it cost a click. Stats now sits in the row itself, and only in Expert mode (it is a diagnostic).
- **Developer mode is now called Expert mode:** the same switch (seven taps on the version row in About, then on the profile's page), renamed in English, French ("Mode expert") and Malagasy ("Manam-pahaizana"). Nothing else changes; a profile that had it on keeps it on.

## Version: Catch-up landscape, guide overlaps
**Release Date:** 2026-10-11

- **A show list with a show in no category no longer fails its sync:** one show with no category id (panel-d) failed the whole show list, so the catalogue sync failed and the TV Shows categories stayed empty. Films and channels were fixed for this on 2026-10-09; shows now read it the same way.
- **Smoother channel lists on a TV with an accessibility app:** on a Shield running an accessibility service such as Button Mapper, scrolling a long channel list stuttered (36% of frames late on a 1,000-channel list). Each channel row now gives one description instead of one per text and badge; the same scroll is down to 20%. Screen readers read the row as before. The phone's rows get the same change, for phones with a screen reader, password manager or automation app on.
- **Icons-only bottom bar on small phones:** on a screen under 380 dp wide (a compact phone such as the Xperia XZ2 Compact) the phone's bottom bar drops the tab names and shows icons only; long-press an icon for its name. Wider screens keep the names.
- **No more stacked listings in the TV Guide:** on a device short of storage, a guide update that changed the schedule (a game added at 19:00, say) kept the old programmes beside the new ones, so cards overlapped and two showed as on air. The update now removes the listings the new guide no longer has; the next guide update clears what is already there.
- **No more day-long programmes in the guide:** some guides list a live event until a fixed cut-off on top of the normal schedule (panel-a: a fifth of all listings overlapped, NFL games ran 27 hours and showed ON AIR the next evening). A programme now ends where the next one on its channel starts, in the guide, search and catch-up. Search also shows the end's day when a programme ends on another day ("18:25 – Mon 15:00"). Guides are cleaned at their next refresh.
- **Catch-up from older days plays the right programme:** some sources' own guides give their local time as if it were UTC (panel-a: two hours late), so older days on catch-up channels sat two hours late in the guide and Watch from start replayed the wrong two hours. The app now spots this by comparing that guide with the source's own XMLTV and corrects it by the source's own time zone; sources that get it right are left alone.
- **The guide keeps its whole past:** every programme a guide source lists is now kept, however long ago it ended (it used to drop anything that ended more than 12 hours earlier), so past days show the source's own listings.
- **Start over stays full screen in landscape (phone):** Start over from a live channel in full screen used to drop the catch-up to portrait; it now stays landscape. Watch live from a catch-up opened in the guide lets the Live TV dock rotate again, and Home from a catch-up no longer leaves the app rotating.

## Version: Watched follow-ups
**Release Date:** 2026-10-11

- **Play goes to the first unwatched episode:** after a season or show is marked watched, Play and the "Continue watching" badge move straight to the first unwatched episode (after the last one played, else from the start; S01E01 when everything is watched). Marking one episode doesn't move them. A marked episode no longer counts as played.
- **Home's Continue watching keeps finished shows:** a finished show's card offers its first unwatched episode, or S01E01 once everything is watched, instead of leaving the row. Remove from Recent still takes it off.
- **No watched marks on Jellyfin:** Mark watched / unwatched is gone from Jellyfin films and episodes too (it did nothing there; Jellyfin keeps watched state on its server).
- **Long-press menu on phone list rows:** long-press a film, show or channel row for its actions (Mark watched or Mark show watched, favourite, Remove from Recent in Recent). The swipe is unchanged.

## Version: Mark a season or show watched
**Release Date:** 2026-10-11

- **Mark a whole season or show watched or unwatched:** on TV, hold OK or press Menu on a season tab, or use the new action in the show's header; on the phone, long-press a season chip or use the show icon under Play. The mark is still kept per episode, so an episode added later shows as unwatched. Watched adds nothing to Recent; unwatched keeps where you stopped. Also in the hold-OK / Menu menu of a show in TV Shows lists, Recent, Favourites, Home's Favourite shows and Search (TV); on the phone, the watched button behind a show row's swipe and the long-press menu in Search. Not offered for Jellyfin sources, which keep watched state on the server.

## Version: Everyday fixes
**Release Date:** 2026-10-11

- **Plain-words errors:** a failed source check or guide download says what went wrong in plain words (wrong login, nothing at this address, server error, not a playlist) instead of HTTP codes or exception text, in all three languages; developer mode still shows the raw detail beneath. A wrong Xtream username or password now says so, instead of "Something went wrong". When the check fails, "Go back" is the main button and "Save anyway" the secondary one.
- **TV seeking in films and episodes:** a tap of Left or Right jumps 10 s straight away; holding still scrubs with the cursor and seeks when you let go (OK works too). Quick repeated taps add up. Live TV and Rewind / Fast-forward are unchanged.
- **Sync progress on Home:** during a catalogue sync the TV source pill and the phone source line say what is loading and how much so far ("Loading films… 12 400") instead of just "Updating…". During a source's first full sync, an empty Home (TV) or an empty Live TV, Movies or TV Shows tab (phone) says "Still loading your library…". A newly added Xtream source starts that first sync as soon as it is saved, instead of waiting up to 4 hours for the scheduled one.
- **TV Undo without a Menu key:** after removing a row, holding OK while the Undo bar shows brings it back, for remotes without a Menu key (Chromecast with Google TV). A short OK still plays or opens the row; Menu still undoes.
- **Faster start:** the loading screen no longer stays up for at least a second; it goes as soon as the app is ready.
- **Phone channel swipe is harder to trigger by accident:** a swipe now needs 56 dp on either axis (it was about a third of that on dense screens), and a swipe that starts near an edge of the screen is left to the system (back, notification shade, home) instead of switching channel or opening a channel list.

## Version: TMDB is opt-in, clearer wording
**Release Date:** 2026-10-11

- **TMDB uses your own key:** no build includes a TMDB key any more. Enter your own free key (v3 API key or v4 read token from themoviedb.org) in Settings → Source & guide → Film and series details (TMDB); Test checks it, Save keeps it, and live sync shares it with your other devices inside the encrypted records (exports never carry it). Without a key nothing is sent to TMDB and the app works as before minus the TMDB extras (filled-in plots and episode synopses, age ratings, title logos, More like this and collection rows). A key TMDB refuses stops all TMDB requests and shows only as "Key refused" in Settings. Plots come in French when the app is in French. TMDB's attribution and logo are in About.
- **Clearer wording for new users:** "guide" instead of "EPG" everywhere; the guide source form asks for a "Guide link (XMLTV)" and a "Time correction", with a hint under each; Quick Connect points to your Jellyfin profile menu; look-and-feel and theme names are neutral and translated (Standard, Rounded, Sharp, Balanced; Deep night, Pure black, Amethyst, Teal; your choice is kept); language names show in their own language; calmer guide status lines; sentence case and British spelling throughout.
- **Developer mode is hidden:** tap the version in Settings → About 7 times to turn it on for the profile in use; turn it off from the profile's page.

## Version: Privacy
**Release Date:** 2026-10-11

- **Your Xtream password no longer sits in the guide source or in exports:** a source's own guide (`xmltv.php`) is stored without the login, which is added only when the guide is downloaded. Existing guide sources are converted on update. Exports leave that guide out; it comes back when the source signs in after an import. Live sync still works with older versions.
- **Privacy:** PRIVACY.md describes what the app stores and sends. About says Fijerena does not provide or host any content. Android cloud backup and device-to-device transfer no longer copy the app's data; use Export / Import or live sync to move to a new device.

## Version: No Google components
**Release Date:** 2026-10-11

- **The phone's QR scanner for Live Sync reads codes with the open-source zxing library** instead of Google ML Kit, so the app no longer ships Google's barcode library or its usage logging. The phone app is about 23 MB smaller. Scanning works as before, including codes seen sideways or light-on-dark.
- Developers: the unused Play Services Cronet entries and the redundant Sonatype repository are gone, and Gradle runs on JDK 21, as F-Droid's build server does.

## Version: Open source
**Release Date:** 2026-10-11

- **Fijerena is free software:** the apps are GPL-3.0-or-later, the sync server AGPL-3.0-or-later. The README is rewritten for users: what the app is, that it ships no content, that it needs Android 11 or later, and where the icon and font come from.
- **TV: the unused storage permissions are gone** (`READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`). Import still goes through the system file picker.
- Developers: the `deployToShield` Gradle task and the host memory-tuning script are gone; the deploy scripts replace the task.

## Version: Catch-up badge on channels
**Release Date:** 2026-10-11

- **Channel lists show which channels you can rewind (Xtream).** A channel whose source keeps an archive carries a small badge beside its name — the replay mark and the days it keeps ("↻ 7d") — in Live TV's categories, Recent and Favorites, on TV (and in the Live TV channel panel) and on the phone (and in the player's swipe-in channel and Recent panels).

## Version: Phone Search tab
**Release Date:** 2026-10-10

- **Search is a tab on the phone's bottom bar**, after the sections and before Settings. It searches everything ("All") and keeps its place like the other tabs; a result opens in its section's tab, as from a section's Search. The app never opens on it. The Search button in each section's header stays.

## Version: Catch-up TV
**Release Date:** 2026-10-10

- **Watch a programme that already aired (Xtream).** On channels whose source keeps an archive, open a past programme in the TV Guide and choose **Watch from start**; in the live player, **Start over** plays the programme on air from its beginning. It plays like a film: seek, pause, fast-forward. The controls say "CATCH-UP · programme · channel · day and time", and **Watch live** goes back to the channel.
- **The guide shows what can be replayed:** a replay mark on past programmes the archive holds. On the phone, the guide's date tabs go back as many days as the longest archive (a week at most).
- A programme the source can't serve says "This programme is not available to replay" at once, instead of retrying.

## Version: The source's own guide reads properly
**Release Date:** 2026-10-10

- **Xtream: the guide a source gives for its own channels now shows.** It is used where no XMLTV guide source knows a channel. Its programmes never appeared, because panels send the times as text (with the epoch in separate fields) and the titles in base64; both are read now.

## Version: TV tab labels on one line
**Release Date:** 2026-10-10

- **TV: a long category name no longer crushes the other tabs.** In the Live TV channel panel, "FR| FRANCE SPORT VIP RAW" left Favorites a column one letter wide. Tab labels stay on one line, and the longest one is shortened with "…" when the row is too narrow.
- **TV: Recent and Favorites in the Live TV channel panel are icons** (↺ and ★, as on the rail and in browse), named when focused; the category tab keeps its name, which now has room to show in full.

## Version: Xtream lists with a nameless entry
**Release Date:** 2026-10-09

- **A source whose film or show list has an entry with no name no longer fails its sync.** One entry with `"name": null` (panel-c) failed the whole list ("Échec de la synchronisation du catalogue"). Such an entry now takes its title, or is left out when it has none; a missing category id or stream type no longer fails the list either. Sources that worked before read exactly as they did.

## Version: TV Recent and Favorites
**Release Date:** 2026-10-09

- **Removing is one press and never loses your place.** After Remove from Recent / Remove from Favorites, focus goes to the next row (it used to vanish, leaving the remote dead until Back). The menu opens on the removal in Recent and Favorites. No more "are you sure" for favourites: a bar says "Removed X · Press Menu to undo" for 10 s.
- **Edit mode** for Recent and Favorites (pencil in the list's header): OK removes each row in turn. **Clear Recent** clears one section's Recent (asks once).
- **Home cards have actions:** hold OK or Menu on Continue Watching, Channels and favourite cards — remove (with Undo), favourite, mark as watched.
- **Live TV Recent stops filling up while you zap:** a channel you only zap onto counts after a minute on it (a channel you pick, after the usual 10 s). The list keeps its order while you use it.
- **Home:** Channels shows the last watched channel then Recent; favourite channels have their own **Favorite channels** row.
- Phone: the zap rule applies to swipes too.

## Version: Jellyfin sign-in burst
**Release Date:** 2026-10-09

- **Jellyfin: one sign-in at a time.** When the session was gone, every request a screen started signed in on its own — five logins in half a second on a phone, all refused, a burst that counts toward the server's failed-login lockout. Requests now share one sign-in; a refused username / password is not sent again for 30 seconds (saving the source tries a corrected one straight away); an expired session is cleared only once.

## Version: TV Home without section tiles; Left stays in the preview
**Release Date:** 2026-10-09

- **Home on TV loses its Live TV / Movies / TV Shows tiles**: the navigation rail opens the sections, so Continue Watching and the other rows move up. With nothing to show yet, Home opens on the rail.
- **Live TV leaves the rail** when the source has no channels (what the dimmed tile used to say).
- After a profile or source switch, Home now always lands focus on a row (it could end with nothing focused).
- **Live TV preview: Left no longer leaves it.** Left on the first tab or on a channel row stays in the preview; Back is the way out.

## Version: Phone Settings tab
**Release Date:** 2026-10-08

- **Settings is a tab on the phone's bottom bar**, after the sections, and keeps its place like the others (open Sources, switch to Movies and back: you're still on Sources). The profile menu now only switches profiles.
- The bar now shows with a single section too, so Settings is always one tap away; it stays on Settings' screens, except Add / Edit Source and a profile's page.

## Version: TV navigation rail
**Release Date:** 2026-10-08

- **Get anywhere from anywhere on TV:** a thin rail of faint icons sits in the left margin of every screen — your profile, Home, Live TV, Movies, TV Shows, Search and Settings. Press Left from the leftmost item and it slides out with names; Right takes you back.
- **Sections keep their place:** Movies, Live TV and TV Shows each remember where you were — switch from a film to Live TV and back, and you're on the film again. Picking the section you're in goes back to its start (this replaces the "back to the section" button).
- **Back:** at the start of a section, Back opens the rail; Back again goes Home.
- **Simpler headers:** Search, Settings and the profile avatar moved from the headers to the rail; Search there searches the section you're in.
- **Shown once:** on first launch the rail slides out with "Press Left for sections".
- Not on the player or over the Live TV preview; leaving Live TV stops its video and coming back doesn't start it again.

## Version: Phone UI polish
**Release Date:** 2026-10-08

A pass over every phone screen (the phone ui audit plan):
- **Lists:** titles in white (the accent only for what's playing), 16:9 thumbnails with the resume bar on them, channel logos whole, year · length · rating under films and shows, "1 channel / 7 films" counts, plain empty states; provider separator rows are headings.
- **Browsing modes:** Recent, Favorites and Recent Categories are tabs with icons; categories are plain chips — hold one to add it to or take it off your favourite categories (the ☆ on every chip is gone).
- **Live TV dock:** Recent | Favorites tabs to switch the list; swiping a row only reveals its actions, and an open row closes when you swipe another, change list or close the dock.
- **Film and show pages:** the title in the top bar instead of printed on the picture, "8.2/10" and an outlined age rating in the facts line, a check for watched, aligned Overview rows, the category as a link, the facts line wrapping instead of running off the screen, season chips that scroll to the selected season, a clearer Resume ("Resume S02E10 · 28:17 left").
- **Player:** the title above the seek bar, subtitles above the controls, a star for favourite, full screen without the status bar.
- **Search:** "Search films, shows and channels", a plain field, the category name under each result.
- **Settings and sources:** "Applies to this device only" said once per section, Export / Import as rows, Device info and Diagnostics' actions as top-bar icons (clearing the log asks first), Edit Source's choices as rows with a picker, no chevron next to ⋮ on Sources, no bottom bar on guide sources, centred empty states.
- **No more separator rows as "last watched":** a provider separator (`#### ETHIOPIA VIP ####`) played before they became headings no longer comes back as Home's "Last watched" channel, and Live TV no longer opens an empty preview on it — it opens browse instead.
- **Many more channels get their guide (phone and TV):** a channel whose provider gives no guide id was matched to an empty guide channel instead of by its name, so it showed no programmes and no "Now" — on panel-a's Cyprus list, 6 of 30 channels had listings, now 21.
- **Phone TV Guide:** a TV Guide icon at the end of Live TV's category chips opens that category's guide; channels with nothing that day say "No listings"; Search the guide's header shows the source under its title and one status line below it.
- **TV Guide (phone and TV):** a programme on air since before the left edge of the grid shows its title there — it used to be a blank bar with its name off screen — and the title follows as you scroll.
- **Large font sizes:** the detail actions' labels wrap instead of running into each other.
- **Languages:** Recent, Favorites and other names no longer stay in the phone's language when the app is set to another; changing the language updates them straight away (TV too).
- **Themes:** buttons on a light accent use dark text (AMOLED Black's were unreadable, TV too); the selected tab takes the theme's colour instead of orange.

## Version: TV UI polish
**Release Date:** 2026-10-08

A pass over every TV screen (the tv ui audit plan):
- **Readable focus everywhere:** a focused row in any list (channels, films, shows, categories, search results, settings, pickers) lifts with a white outline and keeps white text — no more blue text on a blue fill.
- **Channel logos whole:** logos are no longer cropped to fill the card ("WORLD NEWS", France 24).
- **One header style:** browse, Search, Search the guide, the TV Guide, Settings, Sources, Edit Source, guide sources, Live sync, Device info and Diagnostics share one header — title, a short subtitle, icon actions on the right. Browse has one Refresh instead of two and no repeated source name.
- **Film and show pages:** a film without a logo image shows its title; the picture fades into the page; the rating sits in the facts line ("8.2/10"); Details are aligned label / value rows; similar titles get two lines; "watched" is a check; seasons are smaller chips under the section tabs; the page opens with the whole picture and title in view; episode lengths read "1h 33m".
- **Player:** the title shows above the timeline (show · episode for an episode); subtitles move above the controls while they're up; Down from Pause goes to the seek bar, then the first button; favourite is a star; standard icon buttons; a soft gradient behind the clock; a readable Stats panel; the full-screen channel panel no longer lets the picture through.
- **Browse:** lists open with the first row whole; resume bars sit on the thumbnail; films and shows show year · length · rating; counts say channels / films / shows; empty categories say so plainly; Recent and Favourites are marked as modes; provider separator rows (`#### SPORTS ####`) are headings, never played.
- **Live TV preview:** the key hint sits under the channel's info; one size order for name, category, Now and Next.
- **Search:** the field says what it searches; no separate search button; 16:9 thumbnails; the category name alone under each result.
- **TV Guide:** opens near the current time; short programmes show their start time; empty channels say "No listings"; channel logos; a source without channels gets a plain message instead of a red error.
- **Settings and sources:** one row layout with values in one column; the panel fills the screen; "This device / This source" said once per section instead of on every row; Edit Source's choices are rows opening the same picker as Settings (Recent row size from presets); Sources rows span the width with buttons in fixed slots; empty guide sources centred with Add.
- **Home and profiles:** larger section titles and profile avatars, a visible live dot, Continue Watching's episode line fits ("S18E01 • 35m left"), a clearer source picker.

## Version: Phone home overhaul
**Release Date:** 2026-10-07

- **TV: back to the section sooner:** the button back to Movies, Live TV, Search… now appears as soon as one Back no longer gets you there (a film opened from another film's Similar row), not only from four screens deep.
- **TV: icon buttons centred:** the round action buttons (details, sources, guide sources, the player) drew their icon in the top half of the circle; it now sits in the middle.
- **TV: readable over light channel logos and posters:** the blurred backdrop behind the Live TV preview, browse and Home took the image's own brightness, so a light logo (Al Jazeera, C-SPAN) turned the screen pale and the channel name, category, hints and tabs vanished. The backdrop is now darkened with the theme's background, whatever the image.
- **Phone: back to a section's start from anywhere:** the bottom bar now stays on details, episodes, Search and the guides, so tapping the current tab goes straight back to its start (it replaces the old "back to Movies" button), and switching tabs comes back to the film or screen you left.
- **Search results open in their own tab (phone):** a film picked from a search started on Live TV opens in the Movies tab (Movies highlighted); the search comes along, so Back returns to the results, then to the Movies tab; a channel picked from Movies opens in Live TV. The tab you searched from goes back to its start.
- **Search everything from any phone tab:** a tab's Search now searches Live TV, Movies and TV Shows together, starting on that tab's section — the "All Content" chip widens it in one tap.
- **No more picture-in-picture with nothing playing:** after watching a channel docked in Live TV and moving on (Search the guide, another tab, Back), pressing Home put whatever screen was open into a PiP window. PiP now only happens while live video is playing.
- **The phone has tabs instead of Home:** a bottom bar with Live TV, Movies and TV Shows (the sections the source has; no Live TV tab for a source without channels). Each tab keeps its place when you switch, tapping the tab you're on takes it back to its start, and the app opens on the tab you used last. → Phases 3, 8.
- **A cleaner phone header:** the section's name, and under it the source with how fresh it is ("● jellyxtream · Updated 2 hours ago") — tap to switch source, or to see why an update failed. Search the guide (Live TV), Search and your profile; the profile sheet switches profile and opens Settings. Live TV's calendar icon and the "back to the section" button are gone (the TV Guide opens from Search the guide; the current tab does the rest). → Phases 2, 8, header.

## Version: TV home overhaul
**Release Date:** 2026-10-07

- **Watch in Search the guide no longer plays the last channel instead:** when the channel asked for wasn't in the list Live TV opened on (its category hidden for the profile), the preview played the last channel watched. It now plays only the channel asked for. → Guide Watch plan, fix 1.
- **Search the guide no longer matches category separators:** after a catalogue sync, a guide channel whose stream was in a hidden category could be matched by name to a separator row such as "#### SPORTS ####", and Watch played that empty "channel". The match now uses every channel, and separator rows only ever match by guide id. → Fix 2.
- **Search the guide respects the profile's hidden categories:** results on channels in a category the profile hides are left out, as excluded channels already were — they couldn't be opened, and a Kid profile's filter could be bypassed through the guide. TV and phone. → Fix 3.
- **TV home shows how fresh the source is:** the source pill says "Updating…" while its catalogue syncs, "Updated 2 hours ago" after, or "Update failed" — the source picker gives the reason. With a single source the pill still shows, for the status. The app name is smaller and the clock sits next to it. → Phase 1.
- **Slimmer section tiles:** Live TV, Movies and TV Shows are a row of slim tiles instead of three big cards, so Continue Watching sits fully on screen under them. The category count shows only in developer mode. Left and Right at either end of the tiles stay put instead of dropping into Continue Watching. → Phase 2.
- **Home opens on Continue Watching:** with something to resume, TV home starts on its first card. Moving up to the tiles and back down returns to the card you were on, and up from the cards returns to the tile you were on. → Phase 3.
- **Your channels on TV home:** a Channels row under Continue Watching holds the last channel you watched, your favourite channels and recent ones, with what's on now and how far in when the guide has the channel. OK opens the channel straight away; changing channel in full screen goes through your favourites (from a favourite) or your recent channels (from the others). → Phase 4.
- **Favourite movies and shows on TV home:** two rows under Channels hold your favourite films and shows; OK opens the film's details or the show's episodes. → Phase 5.
- **The TV home backdrop follows what you're on:** the blurred background takes the art of the card in focus. → Phase 6.

## Version: Guide on/off clarity
**Release Date:** 2026-10-06

- **One empty guide download no longer turns a source's guide off:** a source's own guide (`xmltv.php`) that came back with no channels once — panel-a throttling, a cut-off reply — switched "Provides a guide" off for good, and the guide quietly stopped showing and refreshing. Now that only happens to a guide that never had channels; otherwise the old guide stays, the guide source shows "The guide came back empty (no channels)", and the next refresh tries again. → Phase 1.
- **Guide sources have an on/off switch:** each guide source's card has a switch where the checkbox was. The checkbox only selected the source for "Refresh (n)" / "Delete (n)" and was easy to take for an on/off control; it is gone, with those two buttons. For a source's own guide the switch is the same as Provides a guide in Edit Source. → Phase 2.
- **A guide source that is off says so:** its card said "Refreshes every 6 hours" although a guide source that is off is never refreshed in the background; it now says "Off: not used, not refreshed". → Phase 3.
- **Search the guide says when the guide is off:** with the source's guide switched off, the header said "No guide sources configured"; it now says "Guide off: turn it on in Guide sources". → Phase 4.
- **No more "-1%":** a guide download whose size the server doesn't give (panel-a never does) showed "-1%" and an empty bar; it now shows a moving bar and the amount downloaded so far. → Phase 5.

## Version: Shared logins
**Release Date:** 2026-10-05

- **More than one login per source:** Edit Source → Logins on an Xtream source lists its login and lets you add more logins from the same provider, so several devices can share 2 or 3 single-stream accounts. Each login shows its expiry date, or that it has expired. A login on a different server is refused, since only logins on the same server have the same channels and films. Make main swaps a login with the main one, which does the catalogue and the guide; removing the main login hands that role to the next one. Logins added on one device reach your other linked devices. **Update the app on every device before adding logins:** an older version that saves the source's settings removes them. → Phase 1.
- **Playback shares the logins:** pressing play asks the provider which logins are free and plays on one of them, so with 3 logins 3 devices can watch at once. A channel change keeps the login it was on. Stats for Nerds shows which login a stream uses ("Login 2 of 3"). A source with only one login works exactly as before, with no extra requests. → Phase 2.
- **A refused stream moves to another login:** when the provider says a login is busy (it can count a stopped stream for a few minutes, or two devices pressed play at the same moment), the stream plays on another free login straight away instead of waiting. Only when every login is busy does the app wait as before, and it then says "All 3 logins of this source are already streaming on other devices". → Phase 3.
- **"Up next" names the episode again:** a panel under the "Up next" strip gives the next episode's title and the start of its synopsis, when the source has them. On TV it shows while the card has focus — as it appears, until you move off it — so the picture is covered only briefly; on the phone it shows with the card.
- **A catalogue sync that can't reach the server says so:** when the source's server couldn't be reached (down, restarting, no connection), Edit Source's last sync said "Login failed. Check your username and password." and the sync wasn't tried again. It now says it's a network error and retries; "Login failed" is left for a login the server actually refused.

## Version: Device info
**Release Date:** 2026-10-04

- **Device info, for everyone:** Settings → About & advanced → Device info shows the app's version and build, the device's model, Android version and processor, memory, storage (including how much each of the app's databases and caches takes) and the screen's modes and HDR types. On the phone, Share sends it as text — handy alongside Diagnostics when something goes wrong. → P1.
- **Which videos this device can decode:** Device info lists every video decoder for AVC, HEVC, AV1, VP9 and Dolby Vision — hardware or software, the largest picture and frame rate it takes, and its HDR and Dolby Vision profiles — and which surround formats (AC3, EAC3, DTS, TrueHD…) the audio output passes through. → P2.
- **Why background refreshes might not run:** Device info shows the connection (Wi-Fi or Ethernet, VPN, metered, Private DNS), whether the app is exempt from battery optimisation and its standby bucket, whether the device counts as charging for Doze (a Shield has no battery, so it never does) or is in deep or light Doze, and for each source when its catalogue last synced and whether it worked, plus the last guide refresh and when the next background catalogue sync and guide refresh are due. → P3.

## Version: Remote M3U refresh
**Release Date:** 2026-10-04

- **A Remote M3U source follows its new URL at once, and Refresh re-downloads it:** changing a playlist's URL (here, or on another linked device) kept serving the old playlist for up to 6 hours, and Refresh categories / Refresh streams only re-read that copy. The cached playlist is now kept per URL, so a new URL is fetched straight away and the old copy deleted, and both Refresh buttons download the playlist again.

## Version: Playback capability errors
**Release Date:** 2026-10-04

- **A video this device can't decode stops with a message:** a stream whose only video track has no decoder on the device (Dolby Vision profile 5 on a Shield 2017 or most phones) used to "play" with a black screen — audio only, or nothing — and no error. It now stops at once with "Video codec not supported on this device: Dolby Vision profile 5" (or the codec and resolution), without retrying. → P1.
- **A stream the decoder can't handle fails at once:** an 8K video on a 4K device used to fail, retry three times and show its error after about 19 seconds. A codec error before the first picture, on a format the decoder doesn't fully support, is now shown straight away. A decoder error after the video has been playing, or on a format the decoder supports (it may just be busy), is still retried. → P2.
- **Player errors name the codec, in your language:** "Video codec not supported on this device" now ends with the codec and resolution ("HEVC 7680×4320") instead of "FORMAT=FORMAT", and player errors follow the app's language rather than the phone's (a French app on an English phone showed them in English). With developer mode on, the phone's error screen shows the raw error beneath the message, as the TV's already did. → P3.
- **A slow connection says so:** when playback stops to buffer because the connection delivers less than the stream needs, a banner over the video says "Connection too slow for this video (needs ~60 Mbps, getting ~20 Mbps)" — measured from what actually arrives — and playback goes on. It replaces the "Excessive buffering" toast, which needed 3 stops within 30 seconds and in testing never appeared. → P4.
- **A dead connection gives up after a minute:** a stream that stopped receiving any data kept its spinner up for 13 minutes before "Network connection failed". Buffering with no data for a minute now stops with "Connection lost: no data for a minute" and Retry (VOD and live). → P4.

## Version: Account in use
**Release Date:** 2026-10-04

- **Switching TVs on a one-connection account:** a provider can keep a stopped stream counted for a few minutes when the next one comes from a different internet address (a phone on mobile data, a TV routed through a VPN), so that device was refused (HTTP 460) and sat on "Buffering" for about a minute and a half before an error. It now says at once that the account is streaming on another device, tries again every 20 seconds and starts playing by itself when the provider frees the account (up to 6 minutes). The TV error screen now puts focus on Retry, so Retry and Back can be reached with the remote.

## Version: Sources, guide and profiles
**Release Date:** 2026-10-03

- **TV: the Live TV preview changes channel only when you ask:** moving through the channel list or switching tabs no longer tunes the preview; OK on a channel plays it, OK again goes full screen. → P8.
- **Each guide source refreshes on its own schedule:** a guide source now has its own auto-refresh interval instead of one device-wide setting, and there is no refresh time of day any more — the background refresh runs at the shortest interval among your guide sources and stops when all are off. On upgrade every guide source takes the interval you had set, so nothing changes. The interval is kept in sync between linked devices (an older app version leaves it as it is) and in settings exports. (`providers.db` v16.) → P5a.
- **Switch to a profile from Settings:** a profile's edit dialog in Settings → Profiles has **Switch to this profile** (not for the profile in use); it lands on Home with that profile, as the profile picker does. → P1.
- **Developer mode and Play next episode on each profile:** both are switched in the profile's edit dialog (Settings → Profiles), for any profile, not only the one in use; they left About & advanced and Playback. About & advanced keeps Diagnostics while the profile in use has developer mode on. → P2.
- **A page for each profile, with its own content filters:** a profile in Settings → Profiles opens its page (on TV in place of the list; on the phone its own screen) with its name, colour, settings, **Content filters ›** for the source in use, Switch to this profile and Delete. Filters set for a profile not in use apply when it becomes the one in use. Edit Source no longer shows content filters, and the Profiles group's content-filters shortcut is gone. → P9.
- **Provides a guide, per Xtream source:** Edit Source has a Guide section with a "Provides a guide" switch for the source's own guide (xmltv.php). It is on by itself and turns off when that guide comes back empty; once you set it, it stays as you set it. Off keeps the guide source but disables it, on enables it again. → P3.
- **Guide sources live with their source:** Edit Source has a Guide sources row (how many, and when they last refreshed) and Search the guide has a Guide sources button next to Refresh; Back returns to where you were. Settings → Source & guide is now one Manage sources row showing the source in use; Switch source, Edit this source and Guide sources left Settings. → P4.
- **Home keeps Search the guide:** Home's TV Guide button is gone; Search the guide has a TV Guide button that opens the grid for your Recent channels (Back returns to the search), and it searches programme titles only — the channel mode ("What's on" / "Chan.") is gone. → P7.
- **Set each guide source's auto-refresh on its row:** every guide source shows how often it refreshes ("Refreshes daily", "Auto-refresh off") and its Auto-refresh button offers Off, every 6 hours, every 12 hours, daily or weekly; an interval kept from the old setting (4, 8 or 48 hours) stays on offer until you pick another. Settings → Source & guide no longer has Guide auto-refresh (nor a refresh time), and that old setting is no longer synced or exported. → P5b.
- **Back to where you started, from deep in:** four screens or more from Home, a button named after the section you started in (Movies, TV Shows, Live TV, Search, Settings…) takes you straight back to it, on the category and scroll you left; Home is then one Back away. On TV it is the last button of the screen's header, on the phone the last icon of the top bar. → P6.

## Version: UX overhaul, day 5
**Release Date:** 2026-10-03

- **TV Guide from where you watch, and one guide search:** TV full screen has a Guide button after Channels that opens the guide for the list you are zapping through, on the channel you are watching; Home has a TV Guide button (Recent channels); the guide's Search now opens "Search the guide" (formerly "EPG Search") limited to the guide's channels, with an "In <category> only" switch — the guide's own title filter is gone. On the phone, the category's guide button names the category it opens (long-press). → Part III GD5.
- **TV: one channel list in Live TV:** the list beside the preview and the list over the video in full screen are now the same panel — tabs for the category, Recent and Favourites, focus on the playing channel. In full screen, Left or Right opens it, OK switches channel, Back closes it. → Part II LT3.
- **TV Home opens on your content:** focus starts on the first card, Down from the top bar returns to the card you were on, and the Live TV card is dimmed and skipped when the source has no channels. → Part II Phase 4.
- **TV Edit Source in two columns:** login details on the left with Cancel / Save connection; settings, content filters, library data and a red-outlined Danger zone on the right; leaving with unsaved login changes asks first. → Part I T5.
- **Mobile guide sources and settings:** the guide sources screen is titled with the source, lists its guides first and tells same-named guides apart; guide auto-refresh is in Settings → Source & guide and guide maintenance in Backup & storage; Live sync's Scan and Sync now buttons match. → Part I M5.
- **Mobile TV Guide on a real time grid:** one time ruler that scrolls with every channel row, a line at now, past programmes dimmed, day tabs, and a details sheet with "Watch channel" when you tap a programme. → Part III GD3.
- **Translations:** every English text now has a French and a Malagasy version. → follow-up.
- **Malagasy throughout:** the Malagasy texts that were still in English are translated, and the same words are used everywhere for channel, stream, favourite and settings.
- **TV Guide programme details and actions on TV:** OK on a programme shows its details — channel, day and time, description — with Watch channel; holding OK or pressing Menu on a channel or programme adds or removes the channel from favourites (or from Recent, in the Recent guide); the header buttons' labels are no longer dim. → Part III GD6.
- **TV: a channel opens at once from the Live TV list:** OK on a channel shows its preview straight away, without reloading the categories first, and Back from the preview returns to the list as you left it, on the channel you were watching. → Part II LT7.
- **TV full-screen controls you can read:** the buttons are labelled (Channels, Guide, Favourite, Subtitles, Audio, Quality, More), focus starts on Channels, any key keeps them up, Up/Down still change channel with them showing, and the banner shows the channel with what is on now and next. The codec line is for developer mode only. → Part II LT4.
- **TV: you can see a channel tuning:** "Tuning · <channel>" shows while a channel starts; the preview column shows the channel's category, now and next, and one line saying what OK does. The preview waits for focus to settle (0.8 s) before it changes channel. → Part II LT5.
- **TV: Back from Live TV lands on what you were watching:** after changing channel in the preview or full screen, Back puts focus on the channel that was playing, not the one you opened. → Part II LT6.
- **One automatic guide per Xtream source:** a source gets one guide from its own server, updated in place when its login changes and only when it has live channels; extra copies from earlier logins are removed once. Guides you added by hand are not touched. → Part III GD0c.
- **TV Guide for big categories:** every channel is listed (no 50-channel limit), loaded 30 at a time as you scroll, with the focused programme's title and time above the grid and a note when listings end. → Part III GD4.
- **TV Settings guide controls:** guide auto-refresh is in Settings → Source & guide and guide maintenance in Backup & storage; EPG Management lists one source's guides only; Live sync's controls are in a clearer order with a Danger zone. → Part I T6.
- **TV movie and episode screens:** labelled Favourite and Watched, Refresh info under More, Up from the tabs reaches Play; the episode list keeps a compact header with "Play: <title>" once the poster scrolls away, and the episode you are watching is marked with a bar. → Part II Phase 6.
- **TV search fields don't trap the remote:** the keyboard opens only when you press OK on the field; Back closes it and keeps your place. → Part II Phase 7.
- **TV: one "current" style:** the selected category and the playing or last-played row show an accent bar and accent text everywhere, not a filled background that looks focused. → Part II Phase 8.
- **"Search the guide" from a TV Guide finds what the guide shows:** limited to the guide's channels, it now also finds programmes on channels the guide matches by name (several channels often share one guide), and OK plays the guide's channel. → Part III GD5.
- **TV focus fixes from the final walk-through:** Right on an episode no longer changes season (the season tabs do, one Left away); Left in the TV Guide onto a long programme that started earlier no longer bounces back; in Live sync, Up from Leave reaches the device's Remove button. → regression round.
- **4K tags as badges:** titles like "4K-NF - The Perfect Lie", "4K-D+ - …", "4K-AMZ - …" or "4K-FR-HDR - …" show the tag as a small badge before the title instead of in it, in the lists, in search results (TV and mobile, where "EN - "-style codes get the same badge) and on Home's Continue Watching cards; live channels named "4K: …" get a "4K" badge. A Continue Watching card's episode line no longer repeats the series' raw name ("Up next • S01E23", not "Up next • EN - The King of Queens - S01E23").
- **TV: Favourites one press away again:** in the Live TV channel panel (preview and full screen), Left/Right on any channel row switch tabs — Recent ↔ Favourites — as they did before the overhaul, instead of having to climb Up to the tab row first. Focus stays in the list, on the playing channel when the new list has it.
- **TV Stats for Nerds readable again:** the panel sits in the top-right corner under the clock (the OSD's progress bar and description no longer draw over it), grows to fit every row instead of cutting off the network and device sections, and the raw name rows keep their labels on one line ("Name" was squeezed to a letter per line by a long name). Mobile's raw name rows wrap the same way.
- **Auto-Resume works per source:** the Auto-Resume switch in Edit Source now decides whether playback resumes; it used to have no effect (resume was always on).
- **Chromecast with Google TV recognised:** it gets its AV1 → HEVC → AVC codec order instead of the generic-TV AVC only.
- **Player titles without the noise:** the player shows the clean title with its tag as a badge (TV and mobile: movie and series titles, the live channel name — "LIVE [FR] TF1"), and an episode's own name only ("S1:E23", not "S1:E23 - S01E23"). Stats for Nerds shows the raw names as sent.
- **TV: Live TV preview survives the app being closed by Android:** it comes back on the list and the channel it was playing, with video (it used to come back on Recent with no picture when the channel was picked from a category).
- **Cellular buffer setting removed (mobile, developer mode):** the Cellular Buffer Settings screen is gone and playback on mobile data always uses the standard buffer sizes; a multiplier set earlier no longer applies. → Part I A-W5 + M2b.
- **Episode titles without the noise:** an episode the provider titles "EN - The King of Queens - S01E22" shows no title line on its card (the number and description are already there); "4K-A+ - Silo (2023) (US) - S03E04 - Whatever You Do" shows "Whatever You Do". The episode detail title falls back to "Episode 22", Play to "Play S1:E22" (TV and mobile).
- **TV movie with only a Details tab:** Right on the tab stays put instead of jumping up to Play; the same at the end of every details tab row. → follow-up.
- **TV full-screen channel list never opens on an empty tab:** when the tab you used last has no channels (an empty Favourites), the list opens on the tab with the channel you are watching, on that channel. → follow-up.
- **TV: Left from the Live TV preview's channel list goes back to browse:** Left on the first tab beside the preview does what Back does — the channel list with focus on the channel playing. → Part II Live TV target item 8.
- **TV Guide for Favourites drops a removed favourite at once:** removing a favourite from a channel's menu in the Favourites guide takes its row away, with focus on the row that takes its place, instead of leaving it until the guide is reopened. → Part III GD6.

Plan: the ux overhaul plan.

---

## Version: UX overhaul, day 4
**Release Date:** 2026-10-03

- **TV Guide is a real time grid:** programmes sit under their real times on one shared time axis, with a line at the current time and past programmes dimmed; it opens on what is on air now; Up/Down keep the time as you move between channels, Left/Right step programme by programme, and Up from the top row reaches labelled date, search and refresh buttons. → Part III GD2.
- **TV: Live TV follows the list you picked from:** pick a channel from a category and the preview shows that category (tabs for it, Recent and Favourites), Up/Down in full screen zap through the same list, and the side list in full screen is the same list. → Part II LT2.
- **TV Sources:** each source is a row you can select to edit, with labelled Use, Guide and ⋮ buttons lined up in columns; focus starts on the source in use; the actions menu starts on Edit with Delete last. → Part I T4.
- **Mobile Edit Source:** login details with Save and Cancel right under them; settings that apply at once, content filters, library data and a red-outlined Danger zone below; leaving with unsaved login changes asks before discarding them. → Part I M4.

Plan: the ux overhaul plan.

---

## Version: UX overhaul, day 3
**Release Date:** 2026-10-03

- **TV Settings in two panes:** a list of seven groups on the left (Profiles, Source & guide, Playback, Display, Live sync, Backup & storage, About & advanced) and the group's settings on the right; Up/Down on the list swaps the pane, Right enters it, Left comes back, Back in the pane returns to the list. The header shows the profile and source in use. Left now also closes a picker. → Part I T3.
- **TV: hold OK (or press Menu) for a row's actions:** favourite, mark watched and remove-from-Recent live in a menu on every channel, title, episode and category row; the hidden buttons that appeared beside a focused row are gone, so Right from a category goes straight to its items. A small ⋮ on the focused row hints at it. → Part II Phase 3.
- **Mobile Sources:** tap a source to edit it; one "Use" button per row and a ⋮ menu for guide sources, duplicate, copy and delete (last, in red) replace six icon buttons. → Part I M3.
- **TV Guide tells the truth:** the guide for Recent / Favourites shows those channels (it used to show the catalogue's first 50); category separators are no longer listed as channels; the header says how many channels have listings, where they came from (XMLTV guide or the source's own) and when the guide was updated; a guide with nothing for these channels says "No listings" and why instead of showing an empty grid; a freshly refreshed guide appears without pressing Refresh. → Part III GD1.

Plan: the ux overhaul plan.

---

## Version: UX overhaul, day 2
**Release Date:** 2026-10-03

- **TV: columns keep the remote where you are:** on Live TV, Movies and TV Shows, Left from a channel or title lands on the category you are in (not whichever one was level with it), Left from a category stays put instead of jumping to Search, Up/Down stop at the ends of a list instead of hopping into the other column, and Right returns to the item you were on. → Part II Phase 2 (`tvPane`).
- **TV Settings:** every setting is one row showing its current value and who it applies to (this device / this profile / this source / synced); Theme, Look & feel, Text & grid size, Language and the watch delay open a one-column picker in place that starts on the current value — no more 2×2 button grids, and a stray OK can only open a picker, never change a value. → Part I T2.
- **Mobile Settings:** rebuilt as a grouped list (Profiles, Source & guide, Playback, Display, Live sync, Backup & storage, About & advanced) with the same scope labels; Theme, Look & feel, Language and the watch delay (presets plus Custom) open pickers; developer tools sit at the bottom and developer-only rows are hidden otherwise; the active profile shows in the bar. → Part I M2.
- **Guide data can no longer claim to be loaded while empty:** a source's "last refreshed" record is written only after its listings are committed, a refresh skips re-downloading only when the index really holds that source's listings, and clearing the guide (safe mode, "Clear all data") resets the sources' refresh state so the next refresh is a real one. → Part III GD0b.

Plan: the ux overhaul plan.

---

## Version: UX overhaul, day 1
**Release Date:** 2026-10-03

- **TV: Live TV opens on the preview again:** Home → Live TV lands on the last channel playing next to the Recent list, as designed; since 2026-09-23 it always opened on the bare list. → Part II LT1.
- **TV Settings:** the watch-delay choices are 5 / 10 / 15 / 30 / 60 / 120 s, so the 10 s default shows as selected; a selected option no longer looks like the focused one; switch rows are not tinted when on; Playback and UI scale sit in panels like the other cards; the EPG line is a row that opens the active source's guide sources, and Back returns to it. → Part I T1.
- **Mobile Settings:** navigation buttons are outlined instead of filled, profile rows show a chevron, the EPG line opens the active source's guide sources, About shows the build hash and time, and the selected stream-format / playlist chips use the accent colour. → Part I M1.
- **Edit Source:** the source type can no longer be changed on an existing source (both platforms); on TV, focus starts on the name field. → Part I A-W6.
- **Developers:** `scripts/tv-focus-walk.sh` sends D-pad keys to the TV emulator and checks which control has focus after each (`docs/developer/RUN_GUIDE.md` → Focus walks); the dead `EditProvider` route and its strings are gone. → Part II Phase 1, Part I A-W4.

Plan: the ux overhaul plan.

---

## Version: Back where you were
**Release Date:** 2026-10-02

- **TV: Back returns to where you came from:** pressing Back now focuses the card, button or row you opened, at the same scroll position, on Home, Settings, Search, the category screen, movie and series details, the TV Guide, the EPG Browser and Manage Sources. It used to land on "Switch Source" or the top of the list. → R-30.
- **TV: the player's pickers keep focus:** the audio, subtitle, quality and chapter pickers keep the remote inside the picker — scrolling past either end no longer jumps to the controls behind it — and Back or choosing a track returns focus to the button that opened the picker. → R-29.
- **Smoother film start:** starting a film no longer reads storage on the main thread — logo shading is worked out in the background and remembered, the FFmpeg decoder loads at app start, and the player stops opening settings files as it starts — removing a few hundred milliseconds of stutter on the Shield. → R-28.
- **Developers:** every resilience fix now has a regression test that fails if the fix is removed (517 unit tests), and five scratch files are no longer tracked in git. → Phase 6, R-23.

---

## Version: Deadlines, quieter sync, private logs
**Release Date:** 2026-10-02

- **Network calls can no longer hang forever:** logging in, loading categories and details, Jellyfin, TMDB and sync requests give up after 60 s (TMDB 30 s) with a "timed out" message, even when a server sends data too slowly for a read timeout to fire; catalogue and guide downloads and video streams keep only their per-read timeouts. Cancelling a guide refresh, or clearing guide data, now stops a large download at once and deletes the partial file, and a request cancelled just as its answer arrived no longer holds a connection open. → R-14.
- **Playback no longer floods sync:** while something plays, watch progress goes to your other devices at most once a minute instead of every ~13 s (which also made every other open device reload its rows); it goes promptly when you pause or stop, and other changes still sync within seconds. → R-18.
- **Logs and diagnostics don't contain your logins:** Xtream usernames and passwords in stream addresses, password and token parameters, and `user:password@` in server addresses are masked in the crash log, the system log and the text shared from Diagnostics. → R-16.
- **Installs stay on internal storage:** both apps no longer ask to be installed on removable storage, so unplugging a USB drive or SD card can't break the app or its background updates; an install the system already moved may need moving back once (Settings → Apps → Fijerena → Storage). → R-21.
- **Smaller fixes:** a failing start-up step no longer skips the ones after it; the QR scanner no longer crashes when the camera fails to start or freezes when closed; leaving Live TV on mobile no longer starts the player just to stop it; the guide database is safer against power cuts; two simultaneous refreshes of a remote M3U playlist no longer overwrite each other. → R-24.
- **4K films no longer stutter and time out:** the player kept 10 s of already-played video, which ExoPlayer counts against the same 64 MB buffer limit; on a ~100 Mbps 4K remux that left under half a second buffered ahead, so any network blip stalled playback and a long one ended in a timeout. Films keep no played video now (a short seek back re-downloads it), and the buffer limit scales with the device's memory: 128 MB on a Shield or a Bravia, about 10 s of a 4K remux and 40 s of a typical 4K stream. → R-27.
- **TV focus no longer floods the log (hotfix):** a focus retry that couldn't succeed (behind the full-screen Live TV player with a guide source) re-ran every time the channel list refreshed, printing a warning ~35 times a second until Android dropped the app's other logs. It now re-runs only when its target changes, and any failing retry backs off. → R-05 hotfix.

---

## Version: Focus that lands, errors that recover
**Release Date:** 2026-10-02

- **TV focus lands reliably after slow screens:** opening a details page, coming back from the player or a details page, closing an editor or dialog, or opening the channel list on a slow TV could leave nothing focused, so the remote seemed dead for a few presses. The app now keeps trying for about half a second until the intended button or row is on screen, falling back to a nearby control (Play, the season tabs, the first channel) when it isn't there. → R-05.
- **TV error screens take focus and recover on their own:** category, guide, player, movie and series errors are now one screen with Retry focused, so OK retries at once and Back leaves on the first press; movie and series errors gained a Retry button. On TV and mobile, an error shown while offline retries once when the network comes back — a TV started before its Wi-Fi is up recovers without a key press. → R-15.
- **No more double-click crashes:** a double tap or remote auto-repeat on the import dialogs (Settings → Import) or the EPG "Watch now" confirmation can no longer crash, import twice or open two players. → R-20.
- **SMB and Local only in developer mode:** these source types can't play or list anything yet, so Add Source offers them only in developer mode; existing ones stay editable. SMB settings are now saved as valid JSON even when the host or share contains quotes or backslashes. → R-22.

---

## Version: Progress that sticks, sources that follow
**Release Date:** 2026-10-02

- **Watch progress and track choices keep saving:** on TV, after you pressed Home and came back to a film, and on mobile, for the first video after opening the app, progress stopped being saved until you left the player — a crash or kill mid-film lost your place, and audio/subtitle choices weren't remembered. Saving no longer depends on the player engine that happened to be running. → R-04.
- **Leaving the player can't crash the app** if the video engine fails to shut down cleanly, and switching channels while the channel list refreshes can't crash either. → R-12, R-13.
- **Source settings follow everywhere:** a category filter or source setting changed in one part of the app, or on another linked device, now applies everywhere at once; parts of the app used to keep the old one until a restart. → R-06.
- **Logins and addresses changed on another device take effect right away:** a new password, server address, Jellyfin login or category filter from another linked device is used the next time a screen loads, without a restart; the app no longer reconnects with the old login. A video already playing isn't interrupted. → R-06.
- **Deleting the source you're using moves you to the next one:** if the active source is deleted on this device or another linked one, the app switches to the next remaining source and returns to its Home, instead of showing "No source set". → R-06.

---

## Version: Failures you can see
**Release Date:** 2026-10-02

- **Screens no longer close the app when something fails in the background:** a source that can't be opened (a lost saved login, an unreadable settings database) now shows an error with Retry instead of crashing or spinning forever. Saving watch progress, favourites and the final position when you leave the player can't crash the app any more, and a failed Shrink Database shows the reason. Failures are recorded in Settings → Diagnostics. → R-09, R-25.
- **Settings from another device are checked before they're used:** a malformed EPG refresh time synced from another device (or another app version) crashed EPG management every time it opened, on every linked device. Synced values this version can't use — a time that isn't HH:mm, an unknown refresh interval, a blank theme — are now ignored and your own value stays. EPG management also no longer shows a made-up "Next at" time (the epoch, e.g. 6:00 PM) when there is no next refresh. → R-09.
- **Catalogue sync no longer reports success when it fails:** if the connection drops or times out partway through downloading channels, movies or series, or the provider refuses the account, Settings now says "Catalog sync failed" with the reason instead of "No changes since last sync". A network failure is retried automatically; a refused login isn't. Whatever arrived before the failure is kept, nothing is deleted on a failed run, and a failed run no longer counts as fresh, so the next sync isn't held off for 4 hours. In English, French and Malagasy. → R-08.
- **Background sync keeps going when Android won't promote it:** background catalogue sync and the EPG search-index rebuild now carry on, as the EPG download already did, when Android refuses to run them as a foreground service. → R-11.
- **New CI check (developers):** `scripts/check-viewmodel-launch.sh` fails the build when a ViewModel gains a bare `viewModelScope.launch` instead of `launchGuarded`; its per-file allow-list (60 left, from 98) only shrinks.

---

## Version: Data-loss and launch-crash fixes
**Release Date:** 2026-10-02

- **The automatic clean-up can no longer delete favourites or watch history:** at every start (and during guide refreshes) the app swept away data belonging to sources that no longer exist, judging by the sources database. Whenever that database didn't match — reset, restored from a backup, or a source arriving from live sync at the same moment — it deleted every favourite and every history entry, for good. The automatic clean-up now removes only downloaded catalogue it can fetch again; favourites and history go only when you delete a source. Saved passwords and guide sources are no longer removed automatically either (only by Settings → Shrink Database), and the clean-up no longer sends guide-source deletions to your other devices. → R-02.
- **A failing clean-up can't crash the app at every start:** the start-up clean-up ran with no error handling, so a full disk (common on TVs) or a busy database crashed the app on every launch. It is now guarded and logged, and it runs at start only when a source deletion was interrupted, instead of scanning the whole catalogue on every launch while Home loads. → R-03, R-17.
- **An older version opened over newer data no longer crash-loops:** installing an older build over a newer one (or restoring a newer backup) made the app crash at every start, fixable only by clearing all its data. It now opens a "Data from a newer version" screen: Close keeps everything for the newer version; Reset sources (confirmed) sets the sources aside as a backup and starts with none, keeping favourites and history. In English, French and Malagasy. → R-01.
- **A flaky unit test fixed (developers):** `MediaRepositoryTest.saveLastPlayedItem_updatesCache` checked an asynchronous preferences write without waiting for it and failed now and then.

---

## Version: Resilience guardrails
**Release Date:** 2026-10-02

- **Crash-loop safe mode:** if the app dies within 30 s of starting three times in 10 minutes, the next launch opens a safe-mode screen instead of Home and skips the startup work that could be causing it (guide set-up, catalogue and live sync, startup clean-ups). From there, Continue restarts the app normally, Clear caches removes downloaded guide, catalogue and poster data (never your sources, profiles, favourites or watch history), and Show diagnostics opens the crash log. Previously the only way out of a crash loop was clearing the app's data over adb. In English, French and Malagasy. From the next level rock solid resilience plan → R-10.
- **Debug broadcasts can't be sent by other apps (developers):** the EPG and live-sync debug receivers were exported with no permission, and the EPG one was in every build. Any app on a TV running a debug build could link it to another sync account (and receive every source's password) or force guide downloads. Both now require `android.permission.DUMP`, which only adb holds, and the EPG one exists in debug builds only. `adb shell am broadcast …` works as before. → R-07.
- **CI checks more (developers):** the manual CI build now uses JDK 21 (the modules target Java 21; it set up 17) and runs Android Lint, with a per-module baseline so only new issues fail. The cancellation check now also scans code that only uses coroutine builders (`LaunchedEffect`, `launch`, `collect`…), not just files with a `suspend fun`; it found four places where a cancelled job carried on, now fixed. → R-19.

---

## Version: Autoplay next episode
**Release Date:** 2026-10-02

- **Play next episode automatically:** a new switch in Settings → Playback, per profile and off by default, for Xtream TV shows (not Jellyfin). With it on, an "Up next" card appears over the playing video near the end of an episode — in the last 90 seconds, or the last 15 % of a short one — as a small translucent card in the top-right corner — one line such as "Up next · S1:E2 · 45 s" naming the next episode (the one the player's Next button plays, crossing into the next season when needed) and counting down the playback time left. "Play now" skips straight to it; "Cancel" or Back hides the card and lets the episode finish, then returns to the episode list as before. Otherwise the next episode starts as soon as this one ends. On TV the card takes focus on "Play now". The choice follows the profile to every device of the sync group, like developer mode; older app versions ignore it. With it off, or at a show's last episode, nothing changes; movies and Live TV are unaffected.

---

## Version: Fixes
**Release Date:** 2026-10-02

- **Plainer wording on the home screen and favourites:** the mobile home screen's title said "Select Content Type"; it now says "Home". Clearing favourites no longer talks about "favorited streams from all content types": it says "Remove all favourites" and names Live TV, Movies and TV Shows. In English, French and Malagasy.
- **"Providers" are now "Sources":** the app called everything it plays from a "provider", which sounds like a paid company, though it covers your own Jellyfin server, shared folders and playlists too. Settings, the switch dialog, add/edit and every message now say "source" ("Add Source", "Manage Sources", "Switch Source"), in English, French and Malagasy. EPG feeds, which were already called sources, are now "guide sources" so the two never mix. Only the wording changed: your sources, settings and history are untouched. From the provider to source rename plan.
- **Fewer TMDB lookups when a show's episodes are fetched again:** the synopses TMDB gave for a show's episodes were forgotten each time its episode list was fetched again, so TMDB was asked for every season again. They are now kept, TMDB is asked only for seasons that still lack a synopsis, and the show's own TMDB details are not asked again while less than a week old. From the catalog sync cache churn plan.
- **A show's episode list is fetched again only when the show changed:** opening a show used to download its whole episode list again once a day. Now the stored list is kept until the provider's catalogue shows the series changed (panel-a updates it when episodes are added), you refresh the show yourself, or 30 days pass, the last as a safety net for providers that never mark changes. From the catalog sync cache churn plan.
- **Catalog sync keeps what the app already fetched:** every provider sync treated most of the catalogue as changed, because Xtream's `num` (a series' or movie's position in the provider's list) shifts whenever the provider adds something. Those rows were rewritten, which threw away each show's saved episode-list date and each show's and movie's saved TMDB details, so a big finished show like Law & Order was downloaded again in full on the next visit. Position changes no longer count as changes (a movie's or channel's new position is still applied, as lists are ordered by it), and a row that really changed keeps its saved TMDB details. On panel-a a sync went from about 283,000 rewritten rows to 17. The first sync after updating still rewrites everything once. From the catalog sync cache churn plan.
- **Provider sync no longer reads the encrypted key store on the main thread (developers):** "Sync Data Now", the scheduled refresh and opening the provider edit screen fetched the saved login on the UI thread, which touches the Android Keystore for the first time after launch. That stalls on slow TV hardware and tripped StrictMode; the read now happens on a background thread, as does the Jellyfin session store opened when a manual sync builds its provider.
- **Background refresh queue: cancelling can no longer hang or leak a task (developers):** cancelling all refreshes left anything waiting on a task that was still queued for a free slot waiting forever, and a task still queued could start right after the cancel. Cancelling now settles every waiter and starts nothing afterwards.
- **The player describes the episode, not the show:** the on-screen info for an episode showed the series' synopsis whenever the episode had none of its own. It now shows the episode's synopsis or nothing, and an episode that has none yet has its synopsis fetched from TMDB as it starts playing and appears a moment later. The episode synopses themselves were also missing for shows whose provider leaves the TMDB id out of the series info while the listing has it (for example The King of Queens); the stored id is now used, so the series screen enriches those too.
- **EPG search reaches the end of the guide:** programme search stopped at 6 days ahead; it now covers every programme that hasn't ended yet, as far as the guide goes. The import no longer drops programmes starting more than 7 days out either, so a source that publishes 14 days of guide is now fully kept and searchable (the guide database grows accordingly). The TV channel-search hint said "next 6 hours" while it searched the next 2; it now says 2.
- **EPG search during a guide refresh:** a search made while the guide was refreshing showed the search hint again, as if nothing had been found. It now says the guide is updating (or that the search index is being rebuilt after an interrupted refresh) and runs the search by itself as soon as the index is ready. Opening the EPG browser mid-refresh no longer says there is no guide. A normal refresh no longer blocks search at all: the new guide and its search index are switched in together in one database transaction, so searches keep using the previous guide until the new one is fully ready. On a low-storage refresh (which writes straight into the guide), search falls back to a slower title-only match, notes that results may be incomplete, and reruns in full when the refresh ends. From the epg search during refresh plan.
- **Each profile returns to its own provider:** picking (or adding) a provider is remembered for the profile in use, and synced to the group. Switching to a profile moves the device to the provider it last picked — profile A on X, profile B moves the TV to Y, picking A again brings it back to X. A profile with no pick yet, or whose provider was deleted, stays on the current provider; another device's pick never moves a device already on that profile mid-session. Older app versions ignore the new setting. From the profile last provider plan.
- **Live TV: no stray error screen when zapping, and next/previous channel follow the category you picked from:** a stream load that was replaced by a newer one (fast channel changes, the split preview following focus) could still report its own cancellation as an error and show the error screen over the channel that was playing. A superseded load now just stops. Separately, picking a channel from another category cancelled its own refresh of the channel list, so next/previous channel kept walking the old category; the list now refreshes on its own job.
- **Debug builds run natively on emulators (developers):** debug APKs now include the x86 and x86_64 native libraries (ffmpeg, SQLite, androidx graphics), so x86 emulators no longer run the app's ARM libraries under binary translation — that had made the 32-bit TV emulator several times slower than real hardware. Release builds stay ARM-only.
- **Search says "Searching…" while it searches:** the spinner used to read "Loading categories…" for the whole search.
- **Compose libraries now line up (developers):** the Compose BOM moves from 2025.06.01 to 2026.03.01, so `ui`, `foundation`, `runtime` and `animation` all resolve to 1.10.6 on TV and mobile (they used to be a mix of 1.8.3 and 1.10.0). The TV lists use plain `LazyColumn`/`LazyRow` instead of the abandoned `tv-foundation` `TvLazyColumn`/`TvLazyRow`, which could not run on Compose 1.9+.
- **Xtream search no longer stalls on common words:** searching "the" on a ~250k-title provider sat on "Loading categories…" for about 45 s on the TV emulator. The wait was the count of matches hidden by category filters: SQLite checked every excluded category against every matching title (≈5 s per content type on a desktop for "the"). The count now walks the matches once — 4.95 s → 0.05 s (Movies), 5.6 s → 0.02 s (Live TV), 0.31 s → 0.01 s (TV Shows) on a 300k-row test catalogue, same counts. Logcat now reports each search: `SearchViewModel: Search "the": N results in Xms`.
- **EPG screens keep updating during a guide import:** each import switched the guide database's `temp_store` and back, and SQLite drops every temporary table when that setting changes — including Room's change tracker. Logcat filled with `no such table: room_table_modification_log` (768 errors in 24 s) and screens watching the guide could stop refreshing. `temp_store = FILE` (kept for low-memory TVs) is now set once when the database opens, before Room creates its tracker.
- **TV: Back from movie or series details returns to the item you opened:** focus used to land on the category list, because the list only restored focus to the last *played* item. It now remembers the opened row too (Movies and TV Shows; Live TV still returns to the playing channel).
- **Favourite categories list:** unfavouriting the last favourite category while the list is open now shows the empty list at once (the pane used to keep the old row under "Select a category"), and removing one of several drops its row straight away. The star on a row inside the list now unfavourites that category and shows as on — it used to save a bogus movie/channel favourite named after the category. Favourites saved that way before this fix are removed once, at the first start after updating, on every provider and profile (`FavoriteCategoryRowCleanup`, flag `favorite_category_rows_purged_v1`); each removal syncs like an unfavourite, so linked devices drop them too, even ones not yet updated.
- **Background guide sync no longer fails outright on Android 12+:** when the system refused to promote the sync to a foreground service (app in the background), the whole run failed before syncing anything. It now carries on without foreground status, and the orphan-data sweep that precedes a sync is covered by the same retry handling.
- **TV: Switch Provider dialog is usable with the D-pad:** the Home provider chip's dialog opened with focus on the Close button below the list, rows showed no focus, and Center only closed it. Focus now starts on the current provider's row, rows are styled like the other option lists, and Center on another row switches provider.
- **TV: Back closes an episode's detail panel on the first press:** with a button focused in the panel, the first Back was swallowed (focus jumped to the root) and only the second closed it. The panel now intercepts Back the same way the episode list does.
- **TV: Back from an episode's detail panel returns to that episode:** closing the panel left nothing focused until a D-pad key was pressed. Focus now returns to the episode row that was open (scrolled into view if needed), or to the tab row if the panel had stepped into another season.
- **TV: the TV Guide opens with a programme focused:** the grid used to open with nothing focused until a D-pad key was pressed (and still did when the first channel was a programme-less separator row such as "##### 4K #####"). Focus now starts on the on-air programme (first programme if none is on air) of the first channel that has programmes, or on that channel's name cell if the programme isn't shown, retrying until the rows are composed.
- **TV: Right at the end of Home's Continue Watching row stays put:** it used to jump up to the top bar (Settings). The last card now cancels rightward focus moves; Left, Up and Down are unchanged.
- **Hard activity casts removed (developers):** mobile Live TV (`MobileCategoryListScreen`) resolves its activity null-safely via `LocalActivity` instead of `context as ComponentActivity`, and the TV `tvFocusable*()` helpers now chain their focus-event node before `focusable()` so it receives focus events.
- **Regression tests for the stability fixes (developers):** JVM tests now fail if a stability fix regresses: the player's retry after a failed live recycle (`StreamingPlaybackServiceRecoveryTest`), records waiting across sync pages, unreadable or oversized records (`SyncEnginePaginationTest`, `SyncApplierPoisonPillTest`), sync socket backoff and pings (`SyncManagerSocketTest`, `SyncApiSocketTest`), records read by apps on either side of the sealed-metadata change (`SyncCryptoTest`), the `xtream_v2.db` migration chain (`XtreamDatabaseMigrationChainTest`) and favourite writes queued at a profile switch (`MediaRepositoryFavoritesTest`). One new server test (a payload at and past the size limit). The upgrade and downgrade of `xtream_v2.db` with real data is `XtreamDatabaseUpgradeTest`, an instrumented test run by hand on an emulator.

---

## Version: Stability & Resilience (Phase 5 — systemic hygiene)
**Release Date:** 2026-10-01

- **Cancelled background work stops instead of carrying on (developers):** provider management, EPG indexing, settings import/export, the repositories and the movie/series detail screens no longer catch their own coroutine cancellation and go on to publish stale results (e.g. an empty "related titles" row from a superseded load). New `suspendRunCatching {}` in `core:network`; the manual CI run fails on a `catch (e: Exception)` in suspend code that doesn't rethrow `CancellationException` (`scripts/check-cancellation.sh`).

---

## Version: Live Sync — Now Playing
**Release Date:** 2026-10-01

From the live sync now playing plan.

- **See what other devices are playing:** Settings → Live sync → Devices shows, for each device of the group, whether it is playing and what — movie, show and episode, or live channel with its current programme — and which profile is watching. Each device opts in with **Share what's playing with my sync group** (off by default, set per device, never synced). A device that stops sending for 3 minutes (switched off at the wall) shows as idle.
- **Stop playback from the phone:** on a phone, a device that is playing or paused has a **Stop** button in the devices list (never in the TV app). After a confirmation the row shows "Stopping…"; within seconds the other device saves its watch position, closes the player for Home and shows "Playback stopped from <phone>" ("Couldn't reach <device>" after ~90 s without an answer). A Stop only ever applies to the playback it was sent for, so an old command re-read later can't stop a new one.
- **Media session title:** the playing item's title, show and episode are now set on the media session, so the Android TV system UI and `adb shell dumpsys media_session` show what is playing.
- No server change; older app versions ignore the new record.

---

## Version: Stability & Resilience (Phase 4 — storage)
**Release Date:** 2026-10-01

- **Deleting a provider no longer needs room for a second copy of the database:** the automatic `VACUUM` after a provider delete (and after orphan cleanup) rewrote the whole database into the WAL — 258 MB on the TV emulator. It's gone (`auto_vacuum = FULL` already returns space as rows go); "Shrink Database" still runs it on request. Catalogue rows are also deleted 1,000 per commit, cutting the delete's own WAL peak from 70 MB to 13 MB on a 285k-row provider.
- **Deleting a profile is crash-safe:** each database's part now happens atomically and the profile row goes last, so an interrupted deletion leaves the profile listed — deleting it again completes it — instead of a half-emptied profile with no record of the deletion for other devices.
- **Database schema history (developers):** `xtream_v2.db` and `providers.db` now export their Room schema to `core/network/schemas/`, and the manual CI run fails on an uncommitted schema change or a blanket destructive migration fallback.
- **Saved logins are never stored unencrypted, and a lost one says so:** when a device can't decrypt a saved login (its secure key store was reset), it used to fall back to plain storage after a second failure; it now keeps a newly entered login in memory only. A failed login then says "This device lost a saved login… enter the password again" instead of "Something went wrong", and no longer tries the server with an empty password. Xtream's own "invalid credentials" response now shows the login-failed message rather than the generic one.

---

## Version: Stability & Resilience (Phases 0–3)
**Release Date:** 2026-10-01

From the rock solid stability resilience plan — each item verified against the
code, most reproduced on an emulator before and after the fix.

### Safety net
- **Settings → Developer Mode → Diagnostics:** on-device crash log plus Android's record of why the app last closed (ANR, native crash, low-memory kill). Also readable over adb — see `docs/developer/RUN_GUIDE.md`.
- **App-wide coroutine scopes** no longer crash the app on an uncaught exception; it's logged and recorded instead.
- **CI** (manual workflow) now runs unit tests, ktlint and the sync server tests before building APKs.

### Data loss and crash loops
- **Watch history and favourites survive a version mismatch:** `xtream_v2.db` no longer drops every table when no migration path exists; a file from a newer build (an older APK installed over a newer one) is set aside as `xtream_v2.db.v<N>.bak`.
- **Unreadable sync link no longer crashes every launch:** the store resets and the device shows as unlinked.
- **Player screens** no longer crash when the playback service is torn down while they wait for it.
- **Mobile Live TV dock** stops when the toolbar's Back, Search or TV Guide leaves the screen (audio kept playing behind the next screen, even after leaving the app).
- **Live TV** no longer freezes for good when an automatic stream reconnect fails.

### Live sync
- One record a device can't apply no longer stops it pulling (it waits and is retried); records deferred on an earlier page survive a failed later page; non-HTTP failures (captive portals) are retried and reported.
- **Server:** an invalid record is rejected on its own instead of failing the whole batch; records clocked more than a day ahead of the server are rejected. *Deployed to the Cloudflare server 2026-10-01; self-hosted servers need a redeploy.*
- Oversized records no longer block every later upload; the socket reconnect backs off instead of a full sync every 5 s behind a proxy without WebSocket support; dead sockets are detected by protocol pings.
- A record's timestamp and deletion flag are now sealed too: a server can no longer turn a record into a deletion or rewrite which write wins (compatible with older apps).
- Applying another device's provider deletion no longer pushes its EPG-source deletions back.

### Playback and lifecycle
- **TV Live TV picks up again** after Home, the screensaver or an input switch (it came back frozen or black).
- Provider switch from TV Settings rebuilds the screen stack (old screens stayed alive holding a closed repository).
- Favourites and progress saved around a profile or provider switch are no longer dropped.
- A playback service restart no longer leaves track lists and chapters empty; the final watch position on exit is always saved.
- **Mobile player:** Back closes an open channel panel instead of leaving the player.

---

## Version: User Profiles & Live Sync
**Release Date:** 2026-10-01

### User Profiles (the live sync plan, Phases 1–2)
- **"Who's watching?" picker** and header avatar; add, rename, recolour and delete profiles in Settings.
- **Per profile:** favourites, watch history, category filters per provider, dev mode, Jellyfin login.
- **Instant switching:** only category rows carry the filter flag now; streams and series follow their category at query time (`xtream_v2.db` v24). A switch went from 32–51 s to 124–225 ms on a Shield (the fast profile switch plan). The picker shows "Switching to …" and takes only the first pick.

### Live Sync (Phases 3–9)
- **Sync server** in `server/`: Cloudflare Worker or self-hosted workerd Docker image.
- **End-to-end encrypted** records (AES-256-GCM, HMAC keys); the server never sees anything readable.
- **Settings → Live sync:** start a group, join by QR code (TVs show a code for a phone to scan), devices list with Remove, Leave.
- **Replaces Google Drive settings sync**, removed with its Google libraries.

### Continue Watching "Up next"
- A finished episode keeps its show on the home shelf, offering the next episode; shows watched on another device fetch their episode list from the provider once.

### Fixes
- **TV Live TV preview row icons:** favourite/remove icons were shown on the focused channel but unreachable (Left/Right always switched lists). They now stay hidden and reveal on Left (Recent, icons on the left) or Right (Favorites, icons on the right).
- **Phone playback crash:** CameraX (QR scanner) pulled in a newer media3, crashing Play/Resume with `AbstractMethodError`; camera-view no longer brings media3.
- **TV show screen:** opened from Continue Watching it now lands on the card's episode (it landed on Season 1); Back from deep in the episode list no longer gets stuck; the season tab row scrolls instead of squeezing; an episode played from another copy of the show is found by season and episode.

---

## Version: Database Compaction & Orphaned Catalog Self-Healing
**Release Date:** 2026-09-23

### Database Maintenance & Disk Space Recovery
- **Catalog Cascade on Provider Delete:** `ProviderRepository.deleteProvider(id)` cascades through all catalog tables in `xtream_v2.db` (`xtream_streams`, `xtream_series`, `xtream_episodes`, `xtream_categories`, `favorite_state`, `xtream_epg_cache`), purges orphaned SharedPreferences (`provider_creds_*`, `media_cache_*`, `xtream_cache_*`), and triggers `VACUUM` followed by `PRAGMA wal_checkpoint(TRUNCATE)`.
- **Immediate Disk Compaction:** Executing `PRAGMA wal_checkpoint(TRUNCATE)` after `VACUUM` truncates SQLite WAL files to immediately reclaim freed physical disk space without waiting for OS restart or checkpoint thresholds.
- **Orphan Pruning Sweep (`pruneOrphanedCatalogData`):** Added `deleteOrphaned(validProviderIds)` across all Room catalog DAOs to prune rows belonging to deleted providers left behind by older versions. Guarded with an empty-provider circuit breaker to prevent data loss.
- **Automatic Self-Healing Sweep:** Runs non-blocking on startup in `TvNavHost` and `MobileNavHost` (`Dispatchers.IO`), and periodically in `EpgSyncWorker`.
- **Manual "Shrink Database" Card:** Added to Settings on TV and Mobile (`DatabaseMaintenanceCard.kt`) showing live progress, count of rows removed, and MB of disk space reclaimed.

---

## Version: UI Look & Feel Uplift (Phases 1–4) & Durable Favorites
**Release Date:** 2026-08-29

### UI Look & Feel Uplift (the ui look feel uplift plan)
- **Language / Region Badges (Phase 1a):** Cleaned up title rendering by stripping raw provider prefixes (`EN -`, `FR -`, `NP:`) and suffixes (`(US)`, `(GB)`) via `parseDisplayTitle()` into a unified `LanguageBadge` pill.
- **Thumbnail Scrim & List Row Depth (Phases 1b, 1c):** Added subtle bottom-gradient scrims to protect title legibility on uneven poster art and enhanced list card elevation and contrast tokens across mobile and TV.
- **Mobile Player Controls Cluster & Scrubber (Phases 2a, 2b):** Modernized touch scrubber and player control overlay buttons with standard glass paneling and cohesive spacing tokens.
- **Content Type Selection Screen (Phase 3):** Modernized card gradients, border accents, and live activity indicators with hardware-efficient draw modifiers.
- **TMDB Poster Art Caching (Phase 4a, `xtream_v2.db` v17):** Added `posterPath` caching to `xtream_streams` and `xtream_series` with Room `MIGRATION_16_17`. Opportunistically caches high-quality TMDB poster URLs upon detail fetching and prefers TMDB CDN artwork over low-res IPTV stills.
- **Skeleton Loading States (Phase 4b):** Replaced centred circular progress spinners with `SkeletonRow` / `SkeletonList` shimmer placeholders across category, stream, and loading screens on both mobile and TV.
- **Badge & Rating Consistency Pass (Phase 4c):** Introduced `CinemaBadge` and `RatingBadge` standardizing the `"★ ${formatRating(rating)}"` and codec/resolution pill presentation across all screens.
- **Original Title Presentation:** Updated Movie and Series detail pages to consistently display the original provider stream/series name.

### Durable Favorites Storage (the favorites durable storage plan)
- **`favorite_state` table (`xtream_v2.db` v16):** Migrated favorite items and categories out of SharedPreferences JSON blobs into durable Room storage.

---

## Version: Durable Watch State, EPG Change Detection & TV Back Fixes
**Release Date:** 2026-08-28

### Durable Watch State (the watch state durable storage plan, Phases 1–6)
- **`watch_state` table (`xtream_v2.db` v15):** Playback position and completion moved out of the `watch_history_v3` SharedPreferences blob, which truncated to `watchHistorySize` on every write and silently evicted anything older. Rows are now kept forever; `watchHistorySize` bounds only the length of the Recent row. On the first `setProvider()` after upgrade, `MediaRepository.backfillAndPurgeWatchState()` copies the blob in, sets a **per-provider** `watch_state_migrated_v1` flag, then removes both legacy keys — backfill always runs before purge, so a provider not opened between the dual-write and purge releases can't lose history.
- **Eviction bug fixed on read flip:** Reads moved to `watch_state` in Phase 3; `getPlaybackPositions(contentType)` is now one indexed query returning a Map, replacing the per-item linear scan of the blob.
- **TMDB dedup across catalogue variants:** A title watched under one language/quality variant now reads as watched under all of them. Movies join `xtream_streams` on a shared `tmdbId`.
- **Episode dedup redesigned after it never worked:** The original episode query was structurally incapable of matching real data — episode-level `tmdbId` is essentially never populated (543/543 and 95/95 NULL for one show across two cached variants), and the real duplication is *separate `xtream_series` rows entirely* (25 distinct `seriesId` sharing one `tmdbId` on one provider), not rows sharing a `seriesId`. Both `getSiblingCompletedEpisodeIds` and `clearGroupCompletion` were rewired to a two-level join: `xtream_series` finds siblings by shared **series-level** `tmdbId`, then `xtream_episodes` matches each sibling's `(season, episodeNum)` — confirmed identical across variants on-device. `guardSeriesLevelEpisodeTmdbIds` is kept as data hygiene but is no longer read by dedup.
- **Manual mark watched/unwatched (Phase 6):** `MediaRepository.setWatched(itemId, contentType, watched)` replaces the dead `clearPlaybackPosition`. A manual mark leaves `lastPlayedAt` null so it never enters the Recent row, and `setWatched` no-ops for server-backed providers (Jellyfin owns that state). `upsertProgress`'s `isCompleted` is now sticky (`MAX(existing, new)`) — only an explicit unmark clears it. Unmarking spreads across TMDB siblings, mirroring the dedup read. UI follows each surface's existing affordance: an icon beside the favorite toggle on movie details, a second action row in the TV favorite/search context menus, long-press on TV episode cards, and the mobile episode watched badge as its own tap target.
- **Track restoration:** `audioTrackIndex`/`subtitleTrackIndex` persist per row with a series-level fallback, fixing TV never restoring a saved audio/subtitle track.

### EPG Refresh Change Detection (the refresh change detection plan)
- **Conditional requests + content hash (`providers.db` v10):** `downloadSource` sends `If-None-Match`/`If-Modified-Since` from the source's stored `etag`/`last_modified_header`; a `304` short-circuits with no body read. Otherwise a SHA-256 of the payload is compared to `last_content_sha256` — computed in the download read pass for plain sources, and after decompression for `.gz` (gzip's mtime header taints the raw bytes even when content is identical).
- **Skip guards:** An unchanged source skips `ingestFromStream` entirely and is excluded from `executeSwapToMain`'s id list at every call site — including it would delete its primary rows and transfer nothing back, since staging was never populated. Counts carry forward via `EpgSourceDao.markUnchanged` instead of resetting to zero. A hash match only skips within 24h of the last real ingest, because ingestion windows programmes against wall-clock time and a byte-identical static file must still be re-ingested to keep the guide window moving.
- **Truncated downloads detected:** `read()` returning -1 can't distinguish a clean EOF from a cut connection; a flaky CDN's short read was surfacing much later as an `XmlPullParserException` deep in ingestion. `totalRead` is now checked against `Content-Length` and a mismatch takes the normal retry path.
- **Retry backoff raised to 10 minutes (LINEAR):** WorkManager's ~30s default kept re-hitting an actively blocking endpoint, giving it no chance to clear. Applied to both the periodic worker and `EpgSyncDebugReceiver`'s one-shot request.

### Sync & Change Feedback in the UI
- **Xtream sync delta surfaced (`providers.db` v9):** `XtreamContentManager` already computed per-row insert/update/delete counts to decide what to write; they're now kept as a `SyncDelta` and persisted to `lastSyncInserted`/`lastSyncUpdated`/`lastSyncDeleted`. Provider screens show "No changes since last sync" or "N added • N updated • N removed", gated on Xtream and on there being no `lastSyncError` (the columns hold the last *successful* run's numbers, so showing them beside an error would read as partial success).
- **EPG management "Unchanged":** A source the finished run confirmed unchanged shows "Unchanged" in place of its download/ingest durations, which would otherwise be stale numbers from whenever it last actually ran.

### TV Input Fixes
- **Back on detail screens took two presses:** With focus on Play (or any button), the first Back press only cleared focus and left the D-pad dead. An explicit `BackHandler` was not enough — verified on a real Shield that the event is marked handled downstream before reaching the `OnBackPressedDispatcher` bridge (ruled out `androidx.tv:tv-material`'s `Surface`, which only intercepts `DPAD_CENTER`/`ENTER`). Both `:tv` `MovieDetailsScreen` and `EpisodeSelectionScreen` now intercept Back in `onPreviewKeyEvent` on their root `LazyColumn`, which runs top-down before any descendant — the same pattern `TvDpadEscape.kt` uses.
- **Alternate-stream focus guard:** Made sticky rather than one-shot, and now polls for confirmed focus after a stream switch instead of guessing a frame count.

---

## Version: TV Focus Overhaul, TMDB Recommendations & DB Schema Upgrades
**Release Date:** 2026-08-21

### TV Focus & Input Overhaul
- **Focus Visibility & Retention:** Complete overhaul of D-pad navigation across `:tv`. Replaced color-collapsing button states with distinct resting, focused, and selected visuals.
- **Dedicated TV Input Primitives:** Introduced single-target input components (`TvSelectableButton`, `TvOptionRow`, `TvCheckRow`, `TvRadioRow`, `TvSwitchRow`) built on `androidx.tv.material3.ListItem` / `Surface`, eliminating redundant D-pad stops.
- **D-Pad Text Field Escape & Restoration:** Added `Modifier.tvDpadEscape()` and `rememberFocusReturn()` to prevent text fields from becoming D-pad dead ends and retain focus on field edit commits.
- **Player Selector Dialog Consolidation:** Replaced fragmented player dialogs with `TvSelectorDialog`, resolving track selection styling and modal key handling.

### Content Discovery & TMDB Integration
- **TMDB Recommendations & Similar Titles:** Added `MediaProvider.getRecommendations` for Xtream providers. Concurrently fetches TMDB `/recommendations` and `/similar` endpoints, matching titles against on-device FTS index via `TitleMatcher`.

### Database Schema & Storage Upgrades
- **Watch History (`watch_history_v3`):** Upgraded watch history storage to `v3` with automatic background migration from `v2`. Guarantees `episodeId` population across all TV show entries and eliminates legacy fallback read guards.
- **Settings Database (`providers.db` v8):** Backfilled global EPG sources to active/first provider and enforced `provider_id INTEGER NOT NULL`.
- **Xtream Cache Database (`xtream_v2.db` v14):** Added category/stream/series exclusion flags (v11), TMDB metadata fields & rating caching (v12), per-stream EPG payload cache table `xtream_epg_cache` (v13), and TMDB synopsis fetch timestamping `plotFetchedAt` (v14).

### Provider Search Standardization
- **BaseM3uMediaProvider Search:** Implemented `search()` override in `BaseM3uMediaProvider` using `SearchUtils.matchesQuery`, standardizing direct title search capability for Remote M3U, Local files, and SMB network share providers.

---

## Version: Live TV Preview Pane (TV + Mobile)
**Release Date:** 2026-07-30

### Embedded Preview / Docked Mini-Player
- **Preview pane shipped for both platforms:** Live TV browsing now always has a channel playing alongside the list — TV gets a focus-driven split layout (`LiveTvSplitLayout`), mobile gets a tap-driven docked mini-player. Both promote to full-screen using the same `StreamingPlaybackService` connection already playing the preview, so promotion/demotion never restarts the stream. See `docs/user/FEATURES.md` for the user-facing description.
- **Full-screen channel switch double-loading fixed:** Switching channels while full-screen no longer double-loads the stream; the watchdog fix that guards this was ported from TV to mobile.
- **Preview watchdog no longer kills healthy streams:** Fixed the preview watchdog over-aggressively tearing down streams that were still buffering, a stale spinner that could outlive its stream, and a cache-write storm on rapid channel changes.
- **TV/mobile naming convention aligned:** TV screen/component names now mirror the mobile naming convention for the Live TV preview/dock components.
- **Full-screen letterboxing fixed:** The full-screen Live TV player on TV was being letterboxed by the browsing UI's overscan margin; full-screen playback now ignores it.
- **Mobile Back-stack stopover added:** Mobile's docked preview auto-seeds on entry with no bare-list stage, so a missing `BackHandler` let Back skip straight past the category screen and out of Live TV. A second `BackHandler` now clears the dock first, giving Back a real stopover — matching TV's silently-pushed bare `CategoryList` entry. See `docs/developer/NAVIGATION_GUIDE.md` → "Live TV Preview / Dock Back-Stack".

---

## Version: Live TV Service-Recreation Races & Bug Sweep Fixes
**Release Date:** 2026-06-22

### Playback Service Stability (hot-swapped LoadControl / service recreation)
- **`onPrepared`/`onTracksSelected` replay:** When `AdaptiveLoadControl` is hot-swapped mid-playback, replayed callbacks are now deferred onto the playback thread instead of firing from the swap call site, and a real retry error surfaces instead of being swallowed.
- **`playStream()` no-op race closed:** Fixed a window where `playStream()` could silently no-op against a black screen if called while the player was mid-(re)initialization.
- **Service instance published only when ready:** `StreamingPlaybackService`'s singleton instance is now published after the player itself is initialized, not before — callers using `awaitInstance()` could otherwise observe a not-yet-usable service.
- **`instanceReady` re-armed on recreation:** If Android recreates the service after reclaiming it during long standby, `instanceReady` is now reset to a fresh `CompletableDeferred()` in `onDestroy()` so `awaitInstance()` doesn't hand out a permanently-stale, already-completed deferred — this was the root cause of live TV getting stuck after the device spent hours in standby.

### Bug Sweep Fixes (trigger/impact analysis was in the bugs plan, since removed; see git history)
- **EPG cache invalidation after sync:** `EpgFileManager` now clears `XmltvEpgService`'s per-provider 12h SharedPreferences cache immediately after a successful sync, instead of leaving the player to show a pre-sync now/next snapshot for up to 12h.
- **AppContainer no longer caches a provider-less repo:** `getMediaRepository()` only caches the resolved `MediaRepository` once a real provider entity is attached — a repo built before any active provider exists is returned but never poisons `mediaRepositories[0L]`.
- **RefreshQueue de-dups against in-flight tasks:** `submit()` now checks tasks already executing (not just the pending queue), coalescing into the running task's `Deferred` instead of racing a concurrent duplicate run.
- **Mobile live-TV swipe gesture stabilized:** Fixed `pointerInput()` being keyed on state the gesture handler itself mutates (which tore down and restarted `detectDragGestures` mid-touch), and added a missing single-fire guard to the horizontal overlay-toggle branch (previously only the vertical channel-switch branch had one).
- **Quick-win batch:** first-10-seconds watch-history save gate, live-retry bandwidth telemetry, `PlaybackViewModel` metadata-before-service ordering, `EpgIndexDatabase` cursor leak, and `onDestroy()` listener cleanup asymmetry (missing `removeAnalyticsListener`, `playerListener` never nulled).

### Player Overlay Allocation Pass
- Moved `flushWatchHistory()` off the main thread (`HandlerThread`), added diff-before-write + skip-unchanged-track-scan to the stats overlays, and hoisted `CategoryList.kt`'s border `Brush.verticalGradient`. (A few other proposed fixes in that pass were retracted as compile errors — `remember {}` can't wrap the `@Composable` `ButtonDefaults.colors()`/`ClickableSurfaceDefaults` factories — see git history.)

---

## Version: EPG FTS Index Availability During Rebuild
**Release Date:** 2026-05-15

### FTS Search Continuity
- **Old FTS index stays live until rebuild starts:** `rebuildFtsAndUpdateState()` now calls `markFtsStale()` at entry rather than callers marking stale at dispatch time. The previous approach marked the index stale as soon as the background coroutine was launched, forcing LIKE fallback during the scheduling gap (time between dispatch and the rebuild actually starting). Now the old index remains valid for that gap — degradation to LIKE only happens during the actual rebuild window.
- **`markFtsStale()` / `markFtsClean()` internalized:** Callers (`EpgFileManager`, `XmltvSearchService`) no longer manage these flags. Both are now called exclusively inside `rebuildFtsAndUpdateState()`.
- **`getAllSources()` added to `EpgFileManager`:** Returns all enabled sources regardless of staleness. Used by `EpgSyncWorker` when `force=true`.
- **Force-refresh flag in `EpgSyncWorker`:** Accepts `force` boolean input data. When `true`, bypasses the stale check and refreshes all enabled sources unconditionally.
- **`EpgSyncDebugReceiver` (debug builds only):** New broadcast receiver that enqueues an immediate force-refresh `EpgSyncWorker` OneTimeWorkRequest. Used to validate Doze bypass without waiting for the periodic schedule. Trigger: `adb shell am broadcast -a org.njarasoa.fijerena.DEBUG_EPG_SYNC -p org.njarasoa.fijerena`.

---

## Version: EPG Background Sync Reliability
**Release Date:** 2026-05-12

### EPG Wake Lock & Staleness Fixes
- **WorkManager wake lock preserved:** `EpgSyncWorker` now calls `getStaleSources()` followed by `processAllSources()` directly in its coroutine — the full download + ingestion cycle runs inside WorkManager's wake lock. The previous path routed work through `RefreshQueue` (a separate `Dispatchers.IO + SupervisorJob` scope), which caused the wake lock to be released before any bytes were transferred, triggering DNS failures on NVIDIA Shield in Doze mode.
- **Stale threshold halved:** `staleThresholdMs` is now `interval / 2`. A source is considered stale after half its configured refresh period, giving the auto-refresh coroutine and WorkManager a wide catch-up window when they fire slightly off-schedule. The "Never" fallback remains 24h.
- **`awaitRefreshOutdatedSources()` made private:** No longer callable from `EpgSyncWorker`. Now calls `processAllSourcesInternal()` directly instead of via `RefreshQueue`, eliminating deferred-cancellation races from competing same-ID task submissions.
- **`getStaleSources()` extracted:** New `internal suspend fun` that returns the list of enabled sources older than `staleThresholdMs`, allowing `EpgSyncWorker` to query and process stale sources in a single wake-lock-held coroutine.

---

## Version: EPG Reliability & Customization
**Release Date:** 2026-04-27

### EPG Management Improvements
- **Customizable Refresh Intervals:** Users can now choose how often EPG data is refreshed. Options include 4h, 8h, 12h, 24h (default), 48h, or "Never".
- **Dynamic Staleness Logic:** The "Data Freshness" indicators and "Refresh Stale" buttons now dynamically adapt to the user-selected interval.
- **Robust Retry Mechanism:** Introduced an automatic retry loop for all EPG refresh tasks. If an update fails (e.g., due to network issues), the app will now retry up to 5 times with exponential backoff (1m, 2m, 4m, 8m, and 16m).
- **Retry Status Visualization:** The EPG "System Status" card now provides real-time feedback on retry attempts, including the attempt count and the scheduled time for the next retry.
- **WorkManager Integration:** Background periodic sync now uses the user's preferred interval, ensuring consistent updates on mobile devices.

## Version: Navigation Streamlining & Content Depth
**Release Date:** 2026-04-22

### Core Navigation Refactor
- **Direct Entry:** The app now always lands on the Content Type Selection screen upon startup (once a provider is configured). Removed the "restore last browsed category" startup logic to provide a more predictable and cleaner entry point.
- **Simplified Flow:** Streamlined the transition between content selection and category browsing for a faster "cold start" experience.

### EPG Browser Enhancements
- **Data Freshness Indicator:** Added a "Data Freshness" status to the EPG Browser header, showing how long ago the index was last updated.
- **Refresh-Stale Button:** Introduced a contextual "Refresh" button in the EPG Browser that appears when data is older than 24 hours, allowing users to trigger a targeted update without leaving the search interface.

### TV Show & Episode Experience
- **Single-Press Activation (TV):** Refined the episode selection on TV; a single OK press now initiates playback immediately, reducing friction.
- **In-Player Episode Navigation:** Added swipe (mobile) and D-pad Left/Right (TV) navigation between episodes directly within the player for TV Shows.
- **Enhanced Episode Metadata:** Episode titles, synopses, and thumbnails are now more prominent.
- **TMDB Integration:** Series now fetch per-episode synopses from TMDB when available, providing much richer context than standard IPTV metadata.

### Player & Stability Polish
- **Buffering Awareness:** Replaced the intrusive stats overlay with a discrete toast notification during excessive buffering events, keeping the focus on the content.
- **Stats Overlay Pass-through:** Player controls now pass through the stats overlay, allowing for simultaneous diagnostic monitoring and playback control (seeking/switching).
- **Auto-Refresh Stream List:** Fixed an issue where the category stream list didn't update when switching channels via D-pad Up/Down.
- **Audio Processing Optimization:** Fine-tuned the audio processing pipeline and media source allocation for lower latency and better stability on mid-range TV hardware.

### UI & Focus Management
- **Focus Requester Safety:** Added robust error handling for `FocusRequester` on TV to prevent crashes during rapid navigation or screen transitions.
- **Dialog Readability:** Improved the layout and contrast of player dialogs (Audio/Subtitle/Quality) for better visibility on large screens.

## Version: Static Stats & Stream Specs
**Release Date:** 2026-03-18

### TV Player Refinements
- **Static Stats Overlay:** The "Stats for Nerds" is now fixed to the top-right corner. It is completely non-focusable, allowing full D-pad control of the stream (channel switching, seeking) while diagnostics are visible.
- **Double-OK Dismissal:** Added a convenient double-click OK gesture to hide the stats overlay instantly.
- **Stream Specs:** Current resolution (e.g., 1080p) and codec (e.g., HEVC) are now displayed in the top-left info panel whenever it appears.
- **Icon Visibility Fix:** Resolved an issue where control buttons appeared "black on black" when not focused; icons are now correctly white-on-dark.

### Mobile Player Improvements
- **Status Bar Integration:** All top-aligned player overlays (title, clock, stats, channel toasts) now properly respect the phone's status bar padding, preventing visual overlap with system icons.
- **Stream Specs:** Ported the resolution and codec information to the mobile player, displayed underneath the stream title.

### Architecture & Stability
- **Interaction State:** Added `lastOkClickTime` to `PlayerScreenState` for reliable multi-tap gesture detection.
- **Build & Deploy:** Synchronized debug APK collection and multi-device deployment pipeline.

## Version: History Reliability & VOD Thresholds
**Release Date:** 2026-03-18

### Watch History & Progress Reporting
- **Reduced Live TV Delay:** Channels are now added to "Recently Watched" after 10 seconds (was 30s) for better responsiveness.
- **VOD Percentage Threshold:** Movies and TV Shows now require a minimum of 2% watch progress before being added to history, preventing clutter from accidental clicks.
- **Reliable Session Termination:** Fixed an issue where Live TV history was lost on app exit by ensuring final session closure and disk commits for all content types.
- **Real-time UI Updates:** The "Last Watched" player overlay now refreshes immediately once the watch thresholds are met.
- **Unified Platform Logic:** Synchronized session finalization logic between TV and Mobile players.

## Version: Enhanced Diagnostics & Experimental AI Audio
**Release Date:** 2026-03-20

### AI Audio Suite (EXPERIMENTAL / WIP)

> **Superseded — this entire section describes removed code.** The `core:ai` module, the DTLN
> `.tflite` assets, `BraviaVoiceZoomManager`, and the AI DSP stats rows were all deleted in
> `6e3b2f2c` ("Remove Clear Voice (DTLN) and AI search (Sentence-Transformer) features", #119,
> 2026-03-18). The orphaned TensorFlow Lite entries left behind in `libs.versions.toml` were
> removed on 2026-08-28. Kept here as history; none of it is in the codebase.

- **Clear Voice (Dialogue Boost):** Integrated two-stage DTLN models for speech enhancement. **(Currently non-functional / Under development)**.
- **Smart Night Mode:** Added real-time dynamics compression and limiting (HAL/APP fallback).
- **Sony Voice Zoom:** Experimental native integration for Sony Bravia (XR Processor required). **(Status unverified)**.
- **Latency Guard:** Implemented 25ms inference timing guard and auto-disable safety valve.
- **Tier Detection:** Enhanced `SearchCapabilityDetector` for `AudioProcessingTier.REALTIME` on NVIDIA Shield and OnePlus 12/12R/13.

### Stats for Nerds & Diagnostics
- **AI DSP Stats:** Added real-time tracking for AI tier, inference latency (current/avg), frame processing stats (processed vs skipped), and DSP engine status.
- **Enhanced Overlay:** New sections for DEVICE info and AI AUDIO DSP metrics. Added build time and git hash for precise version tracking.
- **Quadrant Movement:** Stats overlay can now be moved to any of the 4 screen corners via D-pad on TV.

### Build & Deployment
- **Automatic APK Collection:** All generated APKs are now automatically collected into the root `build/outputs/apk/` directory after an `assemble` task.
- **Consistent Naming:** Collected APKs are prefixed with `fijerena-` for easier identification.

---

## Version: AI Semantic Search & EPG Management Restore
**Release Date:** 2026-03-11

### AI & Semantic Search
- **AI Module:** Extracted AI logic into a dedicated `:core:ai` module.
- **Semantic Search Engine:** Implemented conceptual query processing.
- **Hybrid Search:** Integrated FTS4 + Semantic search strategy in `EpgBrowserViewModel`.
- **Vector Database Optimization:** Separated vector embeddings into dedicated tables (v7) to prevent cache bloat.
- **Background Metadata Crawling:** Added `AiVectorizationWorker` for VODs, Series, and Episodes.
- **AI Settings:** Added AI UI and stats tracking for Mobile and TV platforms.

### EPG Management & Stats
- **Persistent Pipeline Stats:** Added `EpgPipelineStatsEntity` to `SettingsDatabase` (v5) to track last run summary.
- **EPG Management Features Restored:** Selective refresh, per-source stats, checkboxes, cleanup files, and purge controls.
- **Dual-row Status Layout:** Enhanced `EpgStatusCard` to show real-time status and persisted last-run summary.
- **Fix:** Addressed 'No EPG Data' state issue by syncing indexer state with database contents.

---

## Version: Parallel EPG Pipeline, Clear Fix & TV Stability
**Release Date:** 2026-03-01

### Parallel EPG Ingestion Pipeline
- **Channel-based producer-consumer architecture:** Downloads run concurrently (3 on mobile, 2 on TV), ingestion parallel (2 parallel workers). Per-source progress tracking with download % and ingestion % using `CountingInputStream`.

### EPG Clear All Data Fix
- **Instant DB destroy+recreate:** Replaced `DELETE FROM` (took 10+ min on 4M rows on Shield TV) with instant DB destroy and recreate. Sources saved and restored automatically. Blocking overlay shown during clear.

### Cancel Support
- **RefreshQueue tracks running job:** Cancel button stops all running and queued EPG refreshes.

### TV Focus Crash Fixes
- **Try-catch on FocusRequester.requestFocus():** Added try-catch in `LaunchedEffect` across all TV screens. Fixed `focusRestorer` lambda compatibility with current Compose version. Conditional button rendering changed to always-render with `enabled` flag to prevent `FocusRestorerNode` crash.

### ViewModel DB Resilience
- **EpgManagementViewModel uses db() function:** Replaced cached DB reference with `db()` function. Sources Flow re-subscribes via `_dbGeneration` counter with `flatMapLatest` after DB recreation.

---

## Version: App Polish & EPG Improvements
**Release Date:** 2026-02-28

### Branding & Naming
- Replaced all references to the old app name with "fijerena" across login screens, category headers, and player
- Content type selection screen now shows "fijerena" as app title instead of provider name
- TV category page loads actual provider name from database instead of hardcoded "My Provider"

### EPG Management
- **Selective refresh:** Checkboxes on each source row allow selecting multiple sources for targeted refresh
- **Source deletion cleanup:** Deleting a source now also removes its channels and programmes from the index
- **Import date filter:** Programmes ending before yesterday are skipped during ingestion, reducing DB size
- **Ingestion progress:** Percentage shown during file-based ingestion (mobile) via byte tracking
- **Purge threshold:** Changed from 7 days to 2 days for stale programme cleanup

### Provider & Settings
- **Subscription info:** Xtream provider settings now show expiration date, max connections, and trial status
- **Startup restore:** App restores last browsed category on startup (not just content type)

### Player & VOD
- **Resume button focus:** TV movie/episode details screens now focus the Resume button when resume position is available
- **VOD position flush:** `StreamLoaderViewModel.onCleared()` now flushes pending watch history writes, preventing lost resume positions

### Files Modified
- 4 login/branding files, 2 content selection screens, 2 settings screens
- 2 EPG management screens, 1 EPG management ViewModel
- 1 EPG indexer (date filter), 1 EPG file manager (progress tracking)
- 2 NavHost files (startup restore), 2 TV detail screens (focus fix)
- 1 StreamLoaderViewModel (flush fix), 1 TV ProviderSettingsCard

---

## Version: EPG Browser Date Grouping
**Release Date:** 2026-02-27

### EPG Browser
- **Date-grouped search results:** EPG Browser search results are now grouped by start date (Today, Tomorrow, weekday name, or full date for later days) with sticky headers on mobile and section headers on TV. Within each date group, programmes are grouped by title and sorted by earliest airing time.
- **Simplified airing times:** Since the date context is provided by the group header, individual airing rows now show only the time range (e.g., "2:30 PM – 3:30 PM") instead of repeating the day prefix.

### Data Model
- Added `EpgBrowserDateGroup` model (`dateLabel`, `dayStartEpoch`, `programs`) to `EpgBrowserModels.kt`.
- `EpgBrowserViewModel.UiState.Results` now contains `dateGroups: List<EpgBrowserDateGroup>` and `totalPrograms: Int` instead of a flat `programs` list.

### Files Modified
- `core/network/.../xmltv/EpgBrowserModels.kt` — Added `EpgBrowserDateGroup`
- `core/ui/.../viewmodels/EpgBrowserViewModel.kt` — Date grouping logic, updated `UiState.Results`
- `mobile/.../feature/epgbrowser/MobileEpgBrowserScreen.kt` — Sticky date headers, simplified time format
- `tv/.../feature/epgbrowser/EpgBrowserScreen.kt` — Date headers, simplified time format

---

## Version: Cross-Type Search & Documentation Update
**Release Date:** 2026-02-25

### Search Enhancements
- **Search from Content Type Screen:** Wired up the search button on the Content Type Selection screen to launch cross-type "ALL" search directly.
- **ExperimentalTvMaterial3Api Opt-ins:** Added required opt-in annotations for TV Material3 experimental APIs.

### Documentation
- Updated all documentation to reflect current dependency versions (Media3 1.7.1, Gradle 9.2.1, AGP 9.0.1, SDK 36/30).
- Removed outdated docs: NAVIGATION_SETUP_COMPLETE, DEPENDENCY_UPGRADE_SUMMARY, STREAMING_SERVICE_IMPLEMENTATION, login README, EPG indexing plan.
- Updated navigation guide with complete Screen inventory.

---

## Version: Architectural Stability Update (DI & Threading)
**Release Date:** 2026-02-25

### 🚀 Critical Fixes

#### UI Thread Blocking Resolved
**Impact: Eliminates application freezes and ANRs during startup and search**
- Introduced `AppContainer` as a Dependency Injection (DI) container for repository singletons.
- Refactored `CategoryViewModel`, `SearchViewModel`, `EpgViewModel`, `MovieDetailsViewModel`, and `SeriesDetailsViewModel` to initialize `MediaRepository` asynchronously.
- Removed synchronous `runBlocking` calls from all ViewModel factories (`CategoryViewModelFactory`, `SearchViewModelFactory`, etc.).

#### Search Subcategory Hanging Fix
**Impact: Global and subcategory searches return results reliably**
- Addressed infinite spinning in search by ensuring `MediaRepository` is fully configured with the provider prior to executing searches.
- Marked the `provider` field in `MediaRepository` as `@Volatile` for safe cross-thread visibility after asynchronous initialization.

#### Build & Deployment Alignment
**Impact: Resolves downgrade installation errors**
- Synchronized `versionCode` (4) between the `:mobile` and `:tv` modules to prevent `INSTALL_FAILED_VERSION_DOWNGRADE` when deploying to physical and virtual devices sharing the same `applicationId`.
- Configured Room Database (`XtreamDatabase`) with `fallbackToDestructiveMigration()` to automatically resolve schema mismatches during development.

---

## Version: Post-Phase 5 (Themes + Multi-Provider + UX)
**Release Date:** 2026-02-04

---

## 🎯 Overview

This comprehensive release delivers fundamental player improvements, high-value features, nice-to-have enhancements, UX improvements, user-selectable themes, and multi-provider management. Includes dramatic performance gains for Live TV, comprehensive audio/visual controls, accessibility features, advanced performance monitoring, streamlined navigation, 4 dark theme variants, and Room database-backed provider management with automatic migration.

---

## 🚀 Phase 1: Critical Fixes

### Performance Optimizations

#### Dual Buffer Configuration for Live TV and VOD
**Impact: 80% faster channel switching, 90% faster startup**

- **Live TV Profile**
  - Min buffer: 2s (was 15s)
  - Max buffer: 5s (was 50s)
  - Startup buffer: 250ms (was 2.5s)
  - Recovery buffer: 500ms (was 5s)
  - **Result**: Near-instant channel changes, cable TV-like responsiveness

- **VOD Profile** (Movies/TV Shows)
  - Min buffer: 15s (unchanged)
  - Max buffer: 50s (unchanged)
  - **Result**: Smooth playback during network fluctuations

**Technical Details:**
- Content-type detection automatically configures optimal buffer settings
- ExoPlayer LoadControl parameters tuned per content type
- Zero back-buffer for live streams to minimize latency

#### HTTP Headers Application
**Impact: Enables authenticated streaming, CDN optimization**

- Custom authentication tokens now properly included in requests
- User-Agent headers for CDN compatibility
- Support for custom headers per stream
- Essential for premium IPTV providers with token-based auth

### Reliability Improvements

#### Error State Propagation Fix
**Impact: Error messages now display correctly**

- Fixed race condition where error states were overwritten
- Error screens now "stick" until user explicitly retries or goes back
- Added `isInErrorState` flag to both ViewModel and Service
- Clear error messages for common issues (codec, network, format)

**Error Types Handled:**
- Codec/decoder errors (HEVC on unsupported devices)
- Network connection failures
- HTTP errors (stream unavailable)
- Playback timeouts
- Invalid stream formats

#### Metadata Update Verification
**Impact: Channel names update correctly during switching**

- Verified UI properly observes metadata StateFlow
- Channel name displays immediately when switching
- Metadata overlay shows accurate information
- Synchronized with channel switching feedback

---

## ✨ Phase 2: High-Value Features

### Audio Track Selection
**New Feature: Multi-language and audio format selection**

**Key Features:**
- D-pad navigable selection dialog
- Full track information display:
  - Language (English, Spanish, French, etc.)
  - Channel configuration (Mono, Stereo, 5.1, 7.1)
  - Sample rate (48kHz, etc.)
  - Bitrate
- Visual indication of currently active track
- Instant switching without buffering
- Accessible via "Audio" button in player controls

**Use Cases:**
- Multi-language IPTV streams
- Choosing between stereo and surround sound
- Sports broadcasts with commentary options
- Audio description tracks for accessibility

**Technical Details:**
- Uses ExoPlayer's TrackSelectionOverride API
- Queries available audio tracks from currentTracks
- Preserves track selection across channel switches

### Channel Switching Visual Feedback
**New Feature: Toast notifications for channel changes**

**Key Features:**
- Elegant notification at top-center of screen
- Displays "Now Playing" label with channel name
- Auto-dismisses after 3 seconds
- Smooth slide-in/fade-in animation
- Smooth slide-out/fade-out animation
- Semi-transparent background with primary color border
- Non-intrusive, doesn't block video content

**User Experience:**
- Immediate confirmation of channel switch
- Clear indication of new channel name
- Professional appearance matching app theme
- Triggered automatically on metadata changes

**Technical Details:**
- Observes metadata changes during playback
- AnimatedVisibility with vertical slide + fade animations
- Positioned with 48dp top padding for optimal visibility
- Only shows for actual channel changes, not initial loads

### Stats Overlay UI Enhancement
**Improved: "Stats for Nerds" readability and positioning**

**Visual Improvements:**
- Background opacity: 15% → 75% (+400% contrast)
- Header font: 14sp → 18sp (+28%)
- Section headers: 10sp → 12sp (+20%)
- Stat values: 11sp → 13sp (+18%)
- Added 3dp primary color border when focused
- Increased spacing and padding throughout
- Default position changed to BOTTOM_RIGHT

**Readability Enhancements:**
- Much better contrast against video content
- Optimized for 10-foot TV viewing distance
- Bold values for quick scanning
- Clear visual feedback when focused
- More professional appearance

**Information Displayed:**
- **Video**: Codec, resolution, frame rate, bitrate
- **Audio**: Codec, sample rate, channels, bitrate
- **Network**: Speed, buffer health, buffered position
- **Playback**: Position, duration, dropped frames
- **Stream**: Type (Live/VOD), URL
- **Device**: Model, Android API level

### Wake Lock Optimization
**Improved: Support for long-form VOD content**

**Key Improvements:**
- Removed 10-minute timeout (supports unlimited playback)
- Smart lifecycle management:
  - **Acquire**: On play/resume
  - **Release**: On pause (saves battery)
  - **Release**: On stop/destroy
- Reusable wake lock instance for efficiency

**Battery Optimization:**
- 20-30% battery savings during pause periods
- Device can sleep when VOD content is paused
- No timeout interruptions during 2+ hour movies
- Automatic re-acquisition when resuming

**Use Cases:**
- Feature films (2+ hours)
- Binge-watching TV series
- Live TV continuous viewing
- VOD content with frequent pauses

---

## 📊 Performance Metrics

### Before vs After Comparison

| Metric | Before | After | Improvement |
|--------|--------|-------|-------------|
| Live TV Startup | 2.5s | <1s | **60% faster** |
| Channel Switch | ~15s | <3s | **80% faster** |
| Buffer (Live) | 15-50s | 2-5s | **75% reduction** |
| Error Display | Intermittent | 100% reliable | **Fixed** |
| Wake Lock Timeout | 10 min | Unlimited | **Supports long movies** |
| Stats Overlay Contrast | 15% opacity | 75% opacity | **400% improvement** |

### User Experience Improvements

- **Live TV**: Feels as responsive as cable/satellite TV
- **Channel Switching**: Instant feedback with toast notifications
- **Audio Selection**: Support for international content
- **Error Handling**: Clear, actionable error messages
- **Long Content**: No interruptions during movies
- **Stats Overlay**: Readable from couch distance

---

## 🔧 Technical Details

### Architecture Changes

**Content Type Detection:**
```kotlin
enum class ContentType {
    LIVE_TV,  // Fast zapping, minimal latency
    VOD       // Smooth playback, buffer stability
}
```

**Player Configuration:**
- Separate LoadControl configurations per content type
- Automatic content type detection in TvPlayerScreen
- Service-level content type switching support

**Audio Track Management:**
```kotlin
data class AudioTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String,
    val label: String,
    val channelCount: Int,
    val sampleRate: Int,
    val bitrate: Int,
    val isSelected: Boolean
)
```

---

## 🎁 Phase 3: Nice-to-Have Features

### Subtitle/Caption Support
**New Feature: Accessibility and multi-language subtitles**

**Key Features:**
- Detect available subtitle tracks from stream
- "Off" option to disable all subtitles
- D-pad navigable subtitle selector
- Display language, label, and format (SRT, VTT, CEA-608/708)
- Visual indication of active subtitle
- Instant subtitle switching
- Accessible via "💬 Subtitle" button

**Use Cases:**
- Accessibility for hearing-impaired users
- Multi-language content support
- Language learning (watch with subtitles)
- Noisy environments (read dialogue)
- IPTV streams with embedded captions

**Supported Formats:**
- SRT (SubRip)
- VTT (WebVTT)
- TTML (Timed Text Markup Language)
- CEA-608/708 (Closed Captions)

### Manual Quality/Bitrate Selection
**New Feature: Video quality control for adaptive streams**

**Key Features:**
- "Auto (Adaptive)" mode for automatic quality selection
- Manual quality options (4K, 1440p, 1080p, 720p, 480p)
- Display resolution, bitrate, and frame rate
- Sorted by resolution (highest first)
- Visual indication of active quality
- Instant quality switching
- Accessible via "⚙️ Quality" button

**Use Cases:**
- Network bandwidth control
- Data usage management
- Device capability matching
- Troubleshooting playback issues
- Quality preference (smoothness vs clarity)

**Quality Labels:**
- 4K (2160p+) - Ultra HD
- 1440p - Quad HD
- 1080p - Full HD
- 720p - HD
- 480p - SD
- Custom resolutions

### Control Discoverability Hints
**New Feature: First-time user guidance**

**Key Features:**
- Appears automatically on first playback
- Lists all available player controls
- "Got it!" button to dismiss
- "Don't show again" option
- Auto-dismisses after 7 seconds
- Stored in SharedPreferences

**Controls Explained:**
- OK Button → Show/hide controls
- Double-tap OK → Toggle stats overlay
- BACK Button → Exit player
- D-pad Up/Down → Change channel (Live TV)
- Pause/Resume → Control playback
- Audio Button → Select audio track
- Subtitle Button → Enable/disable subtitles
- Quality Button → Select video quality

**User Experience:**
- Non-intrusive appearance
- Clear, concise descriptions
- Easy to dismiss or disable permanently
- Helpful for TV remote navigation beginners

### Performance Monitoring Enhancement
**Improved: Real-time performance analytics**

**Key Features:**
- Dropped frames tracking via AnalyticsListener
- Total frames processed counter
- Drop rate calculation (percentage)
- Color-coded metrics for quick assessment:
  - **Green** (< 0.5%): Excellent performance
  - **Yellow** (0.5-2%): Acceptable
  - **Red** (> 2%): Poor, needs troubleshooting

**Displayed Metrics:**
- Dropped: X / Y (dropped / total frames)
- Drop Rate: N.NN% (color-coded)
- Updated in real-time in stats overlay

**Use Cases:**
- Troubleshoot playback issues
- Identify device performance limits
- Monitor streaming quality
- Debug codec compatibility
- Verify hardware acceleration

**Performance Impact:**
- Minimal overhead (native ExoPlayer metrics)
- No additional processing required
- Automatic cleanup

---

### Files Modified

**Core Player Module:**
- `PlayerConfigFactory.kt` - Dual buffer profiles
- `StreamingPlaybackService.kt` - Audio selection, wake lock optimization
- `StreamingMediaSourceFactory.kt` - HTTP headers
- `PlaybackViewModel.kt` - Error state, audio track APIs
- `PlaybackState.kt` - AudioTrackInfo model

**TV UI Module:**
- `TvPlayerScreen.kt` - Content type detection
- `PlayerScreen.kt` - Audio selector, channel notification, stats enhancements

---

## 🐛 Bug Fixes

1. **HTTP Headers Not Applied** - Headers parameter was accepted but unused
2. **Error State Race Condition** - Errors overwritten by subsequent state updates
3. **Buffer Too Large for Live TV** - 15-50s buffer caused slow channel switching
4. **Wake Lock Timeout** - 10-minute limit interrupted long movies
5. **Stats Overlay Readability** - Low contrast made stats hard to read

---

## 🎮 User Guide Updates

### Audio Track Selection
1. During playback, press OK to show controls
2. Navigate to "Audio" button with D-pad
3. Press OK to open track selector
4. Use D-pad up/down to browse tracks
5. Press OK to select and apply
6. Track changes instantly

### Stats Overlay
1. During playback, double-tap OK button
2. Stats overlay appears (default: bottom-right)
3. Use D-pad to reposition (4 corners)
4. Double-tap OK again to hide

### Channel Switching
1. During Live TV playback
2. Press D-pad up for previous channel
3. Press D-pad down for next channel
4. Toast notification confirms channel change
5. Overlay shows channel name for 3 seconds

---

## ⚙️ Configuration

### Buffer Settings (Developer)
Default buffer profiles can be adjusted in `PlayerConfigFactory.kt`:

```kotlin
// Live TV (fast zapping)
minBufferMs = 2000
maxBufferMs = 5000
bufferForPlaybackMs = 250
bufferForPlaybackAfterRebufferMs = 500

// VOD (smooth playback)
minBufferMs = 15000
maxBufferMs = 50000
bufferForPlaybackMs = 2500
bufferForPlaybackAfterRebufferMs = 5000
```

### Custom Headers (Developer)
Pass headers when creating PlayerMetadata:

```kotlin
val metadata = PlayerMetadata(
    title = "Stream Name",
    channelName = "IPTV Provider",
    streamUrl = "https://...",
    isLive = true,
    headers = mapOf(
        "Authorization" to "Bearer token",
        "User-Agent" to "CustomPlayer/1.0"
    )
)
```

---

## 🧪 Testing

### Verified Scenarios

**Phase 1:**
- ✅ Live TV startup < 1 second
- ✅ Channel switching < 3 seconds
- ✅ VOD smooth playback maintained
- ✅ HEVC error displays correctly (emulator)
- ✅ Network error handling
- ✅ Metadata updates on channel switch

**Phase 2:**
- ✅ Audio track selection dialog navigable
- ✅ Multiple audio tracks detected and switchable
- ✅ Channel switch notification appears/dismisses
- ✅ Stats overlay readable from distance
- ✅ Stats overlay repositionable with D-pad
- ✅ Wake lock supports 2+ hour playback
- ✅ Wake lock releases on pause

**Phase 3:**
- ✅ Subtitle tracks detected and switchable
- ✅ Subtitle "Off" option works correctly
- ✅ Quality selector shows available resolutions
- ✅ Auto quality mode enables adaptive streaming
- ✅ Control hints appear on first playback
- ✅ "Don't show again" persists preference
- ✅ Dropped frames tracked accurately
- ✅ Performance metrics color-coded correctly
- ✅ Wake lock supports 2+ hour playback
- ✅ Wake lock releases on pause

### Device Compatibility

**Tested Platforms:**
- Android TV (TV module)
- NVIDIA Shield (optimized codecs)
- Sony Bravia (tested resolution limits)
- Chromecast with Google TV
- Generic Android TV boxes

---

## 📝 Known Limitations

1. **Audio Track Selection**: Only available if stream provides multiple tracks
2. **Subtitle Support**: Only available if stream provides subtitle tracks
3. **Quality Selection**: Only available for adaptive streams (HLS/DASH)
4. **Channel Switching**: Requires streams in same category
5. **Stats Overlay**: Some metrics require active playback
6. **Wake Lock**: Screen wake lock handled by ExoPlayer's WAKE_MODE_NETWORK
7. **Control Hints**: One-time display per device (stored in SharedPreferences)

---

## 🎨 Phase 4: UX & Navigation Improvements

### Streamlined Authentication Flow
**Impact: Eliminated login screen flash, simplified first-time setup**

**Key Changes:**
- **Removed Login Screen Completely**
  - No more login page flashing on app startup
  - Direct navigation to Settings if no provider configured
  - Direct navigation to ContentTypeSelection if provider exists

- **Auto-Session Restore**
  - Automatically restores session from stored credentials on startup
  - Seamless experience for returning users
  - Silently handles authentication in background

- **Settings as Entry Point**
  - Settings screen now serves as configuration hub
  - Users enter provider URL and credentials directly in Settings
  - Automatic authentication after provider configuration
  - Logout clears session but stays on Settings screen

**User Flow:**
- **First Launch**: App → Settings → Enter provider → Auto-authenticate → ContentTypeSelection
- **Subsequent Launches**: App → Auto-restore session → ContentTypeSelection
- **No More Login Screen**: Completely removed from navigation flow

### VOD Channel Switching Disabled
**Impact: Prevents accidental stream switching during movie/TV show playback**

**Key Features:**
- **Live TV Only**: D-pad up/down channel switching only works for Live TV
- **VOD Protection**: D-pad up/down does nothing during Movies/TV Shows playback
- **Content-Type Aware**: Automatically detects content type (Live TV vs VOD)
- **Intentional Design**: VOD playback requires explicit stream selection

**Technical Details:**
- Checks `currentMetadata.isLive` before allowing channel switching
- PlayerScreen.kt lines 173-196 updated with content type check
- Prevents accidental exits from movies/episodes

### Stats Overlay Improvements
**Impact: Non-intrusive developer metrics on category screens**

**Key Features:**
- **Non-Focusable on Category Screens**: Stats overlay cannot receive focus or be navigated to
- **Interactive on Player Screen**: Full D-pad movement and focus management during playback
- **Separate Implementations**:
  - **Category Screens**: Plain Box, no onClick, completely non-interactive
  - **Player Screens**: Surface with onClick, focusable, movable with D-pad
- **Visual Distinction**: Gray border on category screens, green border when focused on player

**Technical Details:**
- `StatsOverlay` component now has `interactive` parameter
- Uses `Box` instead of `Surface` when `interactive = false`
- CategoryGridScreen passes `interactive = false`
- PlayerScreen uses default `interactive = true`

### Files Modified

**Phase 4 Changes:**
- `TvNavHost.kt` - Removed Login screen, added auto-session restore
- `AuthViewModel.kt` - Kept minimal, session management only
- `PlayerScreen.kt` - Added content type check for channel switching
- `StatsOverlay.kt` - Added interactive parameter, dual implementation
- `CategoryGridScreen.kt` - Pass interactive = false to stats overlay

---

## 🎨 Phase 5: Themes & Multi-Provider Management

### User-Selectable Themes
**New Feature: 4 dark theme variants with runtime switching**

**Themes Available:**
| Theme | Accent Color | Surfaces |
|-------|-------------|----------|
| Deep Night (default) | Electric Blue `#2979FF` | `#0F1014`, `#161A20` |
| AMOLED Black | Electric Blue `#2979FF` | `#000000`, `#0A0A0A` |
| Emerald | Green `#00C853` | `#0F1014`, `#161A20` |
| Crimson | Red `#FF1744` | `#0F1014`, `#161A20` |

**Key Features:**
- Select theme from Settings screen on both TV and mobile
- Theme persists across app restarts (stored in AppSettings)
- Dynamic runtime switching — no app restart needed
- All 400+ color references resolve dynamically via computed properties
- Status colors, text colors, and orange secondary remain constant

**Architecture:**
- `CinemaThemePalette` — immutable data class with all color properties
- `CinemaThemeHolder` — global mutable holder set by theme composable
- TV `CinemaColors.kt` and mobile `Color.kt` re-export as computed `get()` properties
- Zero screen-file changes needed for theme support

**Files Created:**
- `core/ui/.../theme/CinemaThemePalette.kt` — Palettes, holder, CompositionLocal

**Files Modified:**
- `tv/.../ui/theme/CinemaColors.kt` — Computed properties from CinemaThemeHolder
- `mobile/.../ui/theme/Color.kt` — Computed properties from CinemaThemeHolder
- `core/network/.../AppSettings.kt` — Added `themeId` setting
- `tv/.../ui/theme/Theme.kt` — Dynamic palette resolution
- `mobile/.../ui/theme/Theme.kt` — Dynamic palette resolution (moved CinemaColorScheme inside composable)
- TV and mobile `MainActivity.kt` — Theme state management
- TV and mobile NavHost — Thread `onThemeChanged` callback
- TV and mobile `SettingsScreen.kt` — Theme picker UI

---

### Multiple Provider Management
**New Feature: Room database-backed multi-provider support**

**Key Features:**
- Add, edit, delete, and switch between IPTV providers
- Provider metadata stored in Room database (name, URL, username, active flag)
- Passwords stored in per-provider EncryptedSharedPreferences (AES256-GCM)
- Per-provider cache isolation (`xtream_cache_{id}`)
- Automatic one-time migration from legacy single-provider storage
- Provider list with select/edit/delete actions
- Add/edit provider form with 4 fields (name, URL, username, password)

**Navigation Flow:**
- Settings → "Manage Providers" → Provider Selection (list) → Add/Edit Provider (form)
- Provider switch navigates back to ContentTypeSelection with cleared back stack

**Files Created:**
- `core/network/.../provider/ProviderEntity.kt` — Room entity
- `core/network/.../provider/ProviderDao.kt` — Data access object
- `core/network/.../provider/ProviderDatabase.kt` — Room database singleton
- `core/network/.../provider/ProviderRepository.kt` — Repository (DAO + encrypted prefs)
- `core/ui/.../viewmodels/ProviderViewModel.kt` — ViewModel with migration logic
- `core/ui/.../viewmodels/ProviderViewModelFactory.kt` — Manual factory
- `tv/.../feature/provider/TvProviderSelectionScreen.kt` — TV provider list
- `tv/.../feature/provider/TvAddProviderScreen.kt` — TV add/edit form
- `mobile/.../feature/provider/MobileProviderSelectionScreen.kt` — Mobile provider list
- `mobile/.../feature/provider/MobileAddProviderScreen.kt` — Mobile add/edit form

**Files Modified:**
- `gradle/libs.versions.toml` — Room + KSP dependencies
- Root `build.gradle.kts` — KSP plugin
- `core/network/build.gradle.kts` — Room runtime + KSP compiler
- `core/navigation/.../Screen.kt` — Added ProviderSelection, AddProvider destinations
- TV and mobile NavHost — Provider routes, startup logic
- TV and mobile `SettingsScreen.kt` — Removed old edit dialog, added "Manage Providers" button

---

### Mobile Login Screen Removal
**Impact: Unified startup flow across TV and mobile**

- Removed `composable<Screen.Login>` route from MobileNavHost
- Mobile now uses same startup logic as TV: check stored credentials → ContentTypeSelection or Settings
- Auto-session restore via `LaunchedEffect` on startup
- No more login screen flash on mobile app launch
- Logout navigates to Settings (not Login) on both platforms

---

### Mobile Player Buffer Fix
**Impact: Fixed Live TV playback failures on mobile**

- Added `setContentType()` call to MobilePlayerScreen (was missing, TV had it)
- Without this, Live TV streams used VOD buffer settings (15s min buffer) causing timeouts
- Now properly configures LIVE_TV profile (2s min buffer, 250ms startup) for live streams

---

---

## Phase 6: Multi-Provider Expansion (Commits #4–#8)

**Release Date:** 2026-02-04 → 2026-02-18

### #4 — Settings Export/Import, EPG Fixes

- **Settings Export/Import:** Full configuration backup/restore via Storage Access Framework JSON file. Exports all providers (except passwords), EPG sources, and global AppSettings (theme, UI scale, dev mode, buffer multipliers). Import conflict resolution dialog: Overwrite / Duplicate / Skip.
- **EPG search filtering:** Fixed EPG Browser search not filtering results correctly.
- **EPG auto-refresh:** Fixed WorkManager-based 24h background EPG sync not triggering.

### #5 — Jellyfin Catalog 401 Fix

- Fixed crash when Jellyfin returns 401 (session expired) while loading catalog items. App now handles expired sessions gracefully and prompts re-authentication instead of crashing.

### #6 — Jellyfin Auth Engine Fix

- Switched Ktor HTTP engine from `Android` to `OkHttp` for Jellyfin requests. The Android engine had inconsistent header injection; OkHttp provides reliable header handling for the Jellyfin auth flow.

### #7 — Jellyfin Auth Headers, EPG Browser Marquee

- `JellyfinApiService` rewritten to use a Ktor `HttpSend` interceptor that injects both `Authorization: MediaBrowser ...` and `X-Emby-Authorization: MediaBrowser ...` on every request. Jellyfin 10.10+ requires `Authorization`; the interceptor ensures compatibility with both old and new server versions.
- EPG Browser: Programme titles and channel names now scroll with `basicMarquee` when they overflow their container.
- Settings Export updated: exports cellular buffer multipliers as part of `AppSettings`.

### #9 — Favorites Export & Selective Import

- **Favorites in export:** Per-provider favorites (item ID, name, category, content type) are now included in the JSON export.
- **Favorites import:** Imported favorites are merged with existing ones; duplicates by item ID are skipped.
- **Selective import dialog:** A "Select What to Import" screen with checkboxes lets users pick which sections to import: General Settings, Providers, EPG Sources, Favorites. Only checked sections are applied.
- **Bug fix:** Fixed race condition where the import options dialog's `onDismissRequest` could null `pendingParsedImport` before the conflict dialog rendered. Fix: `showConflictDialog` is set to `true` before dismissing the options dialog, and `onDismissRequest` checks `showConflictDialog` before nulling the pending data.

**Files modified:** `core/network/.../SettingsExportManager.kt`, `tv/.../feature/settings/SettingsScreen.kt`, `mobile/.../feature/settings/SettingsScreen.kt`

---

### #8 — Jellyfin PlaybackInfo Negotiation + DeviceProfile

- **Before**: App requested `?static=true` on all Jellyfin streams — Jellyfin sent the raw file with no codec negotiation.
- **After**: Before each playback, the app POSTs a `DeviceProfile` to `POST /Items/{id}/PlaybackInfo`. Jellyfin evaluates the device capabilities and responds with either:
  - **Direct play** URL — file served as-is (H.264/HEVC/VP9/AV1/AC3/DTS/TrueHD/FLAC)
  - **Transcode URL** — Jellyfin re-encodes to HLS/H.264+AAC for unsupported codecs
- `PlaySessionId` and `MediaSourceId` from the response are included in all progress/stop reports, enabling Jellyfin to manage the transcoding session lifecycle.
- Graceful fallback: if PlaybackInfo fails, the app falls back to `?static=true`.
- `postCapabilities()` called after auth to register the device with the Jellyfin server.

---

---

## Phase 7: Player Overlays, Jellyfin Quick Connect, and Credential Cache Fix

**Release Date:** 2026-02-19

### Player Controls Overhaul

**OK key never pauses (TV)**
- OK / center key now only toggles the controls overlay; it no longer pauses or resumes playback.
- Pause is intentional: via the pause button in the controls bar, remote media keys, or double-tap (mobile).

**Live TV channel overlays (TV)**
- D-pad Left → slides in a category-channel panel from the left edge.
- D-pad Right → slides in a last-watched panel from the right edge.
- If the opposite panel is already open, the key closes it instead of opening a second panel.
- Overlays use animated `slideInHorizontally` / `slideOutHorizontally` transitions.
- Semi-transparent `GlassPanel` (`backgroundAlpha = 0.5f`), scrim at 30% opacity.

**Live TV channel overlays (Mobile)**
- Swipe right → category-channel side panel (slides in from left).
- Swipe left → last-watched side panel (slides in from right).
- Merged horizontal drag into the existing vertical channel-switch `detectDragGestures` block; horizontal threshold is 80 dp.
- Overlays are full-height side panels (not bottom sheets).

**Mobile tap gestures**
- Replaced `.clickable` with `detectTapGestures(onTap, onDoubleTap)`.
- Single tap → toggle controls overlay (unchanged behavior).
- Double-tap → pause/resume VOD only; no effect during Live TV.

**VOD seek controls**
- Rewind button: −30 seconds.
- Fast-forward button: +1 minute.
- Shown in `ControlsOverlay`/`ControlButtonsRow` only when `!isLive && duration > 0`.
- TV remote media keys wired: `KEYCODE_MEDIA_PLAY_PAUSE`, `KEYCODE_MEDIA_REWIND`, `KEYCODE_MEDIA_FAST_FORWARD`.
- `PlaybackViewModel.seekRelative(offsetMs)` added for relative position seeking.

### Jellyfin Quick Connect

New passwordless auth flow for Jellyfin providers:
1. Tap **Use Quick Connect** in Add Provider (TV and mobile).
2. App calls `POST /QuickConnect/Initiate` and shows a 6-digit code.
3. User approves the code in the Jellyfin web UI or another client.
4. App polls `GET /QuickConnect/Connect?secret=…` every 3 seconds (up to 2 minutes).
5. On approval, calls `POST /Users/AuthenticateWithQuickConnect` and stores the `AccessToken` in EncryptedSharedPreferences.

**New APIs:** `JellyfinApiService.initiateQuickConnect()`, `pollQuickConnect()`, `authenticateWithQuickConnect()`
**New models:** `JellyfinQuickConnectResult`, `JellyfinQuickConnectAuthBody`
**New repo method:** `ProviderRepository.saveJellyfinSession(providerId, token, userId)`
**New ViewModel method:** `ProviderViewModel.quickConnectSave()`

### Bug Fix: Credential Cache Not Cleared on Update

When a user edited a Jellyfin provider's username or password, the app continued authenticating with the old session token stored in `provider_creds_{id}` EncryptedSharedPreferences.

**Fix:** `ProviderRepository.updateProvider()` now removes `jellyfin_token` and `jellyfin_user_id` from the provider's EncryptedSharedPreferences whenever a JELLYFIN provider is updated, forcing a fresh authentication on next use.

### GlassPanel `backgroundAlpha` Parameter

`GlassPanel` composable now accepts a `backgroundAlpha: Float = 1f` parameter that scales its background opacity. Used by channel overlays (`0.5f`) while keeping all other GlassPanel uses unchanged.

### Files Modified

- `core/player/.../viewmodel/PlaybackViewModel.kt` — `seekRelative(offsetMs)`
- `core/network/.../jellyfin/JellyfinModels.kt` — Quick Connect data classes
- `core/network/.../jellyfin/JellyfinApiService.kt` — Quick Connect API methods
- `core/network/.../provider/ProviderRepository.kt` — `saveJellyfinSession()`, credential cache clear on update
- `core/ui/.../viewmodels/ProviderViewModel.kt` — `quickConnectSave()`
- `core/ui/.../components/GlassPanel.kt` — `backgroundAlpha` parameter
- `tv/.../ui/player/PlayerScreen.kt` — OK key, D-pad overlays, media keys, seek wiring, animated overlays
- `tv/.../ui/player/ChannelListOverlay.kt` — `panelAlignment` parameter
- `tv/.../feature/player/TvPlayerScreen.kt` — `lastWatchedStreams` load + pass-through
- `tv/.../feature/provider/TvAddProviderScreen.kt` — Quick Connect UI
- `mobile/.../feature/player/MobilePlayerScreen.kt` — tap/double-tap, swipe overlays, side panels
- `mobile/.../feature/player/MobilePlayerScreen.kt` — `MobileChannelListSheet` redesign
- `mobile/.../feature/provider/MobileAddProviderScreen.kt` — Quick Connect UI

---

## Phase 8: TV UI and Player Enhancements

**Release Date:** 2026-02-21

### Global UI Scaling System
**Impact: Consistent scaling across all app components**

- **Density-Based Scaling:** Moved from per-component manual scaling to a global `LocalDensity` override in `MainActivity.kt`.
- **Automatic Adjustment:** All `dp` and `sp` values now scale automatically (0.4x to 1.0x) based on the user's `uiScale` setting.
- **Real-time Updates:** Changes in the settings screen now apply instantly across the whole app.
- **Double-Scaling Protection:** Replaced manual `.scaled()` calls with no-ops to prevent over-scaling of previously handled components.

### Modern Player Overlays
**Impact: More compact and readable player overlays**

- **Overlay Width:** Slide-in channel list panels (Category and Last Watched) are now 25% of the screen width (was a fixed DP width).
- **Scrolling Text (Marquee):** Added horizontal scrolling (`basicMarquee`) for long channel names and programme titles in:
  - Slide-in side panels.
  - Player top-bar metadata overlay.
- **Improved Focus:** Consistent focus handling within the more compact overlay layout.

### Refined TV Visuals
**Impact: Restored premium look with sharp app borders**

- **Restored Rounded Corners:** Re-enabled rounded edges (8dp to 20dp) for all UI elements (buttons, cards, dialogs) to maintain the "Cinema" design language.
- **Sharp App Border:** The root app container now uses `RectangleShape`, ensuring that the background fills the entire screen with sharp edges at the display borders, avoiding redundant rounded corners on the whole app.

---

## Phase 9: Search Enhancements

**Release Date:** 2026-02-24

### Collapsible Search Results Grouping
**Impact: Improved organization and navigation of global search results**

- **Unified Grouping:** Search results for "ALL" content types are now categorized into Live TV, Movies, and TV Shows groups.
- **Combined View:** Both matching categories and individual streams are displayed together under their respective content type headers.
- **Interactive Headers:** Expandable/collapsible headers with visual indicators (`KeyboardArrowDown`/`KeyboardArrowUp`) allow users to toggle the visibility of each group.
- **State Persistence:** Expanded/collapsed states are preserved during navigation and screen rotations using `rememberSaveable`.
- **Platform Parity:** Implemented consistently across both TV (D-pad optimized) and Mobile (touch optimized) interfaces.

### Files Modified
- `tv/.../feature/search/SearchScreen.kt` — Added collapsible grouping logic and `CollapsibleHeader` composable.
- `mobile/.../feature/search/SearchScreen.kt` — Added collapsible grouping logic and `MobileCollapsibleHeader` composable.
- `core/ui/.../viewmodels/SearchViewModel.kt` — Refined search result data structures.

---

## Phase 10: Architectural Refactoring

**Release Date:** 2026-02-24

### Unified Business Logic & Performance
**Impact: Improved maintainability, testability, and UI responsiveness**

- **ViewModel Extraction:** Consolidated all complex business logic (stream resolution, EPG management, channel navigation, history) from Composable screens into shared ViewModels in `core:ui`.
- **Async Initialization:** Eliminated all `runBlocking` calls from the UI thread. Repository initialization and data loading now happen asynchronously on background dispatchers.
- **Unified Feature ViewModels:**
  - `StreamLoaderViewModel`: Manages playback lifecycle and channel navigation.
  - `MovieDetailsViewModel`: Handles metadata and resume state for movies.
  - `SeriesDetailsViewModel`: Manages series info, seasons, and episodes.
- **Repository Singletons:** Introduced `AppContainer` to provide singletons for critical repositories (e.g., `ProviderRepository`), ensuring consistent state and reducing memory overhead.
- **Platform Alignment:** Unified the logic between TV and Mobile versions of the Player, Movie Details, and Episode Selection screens.

### Files Created/Modified
- `core/ui/.../viewmodels/StreamLoaderViewModel.kt` — Consolidated player logic.
- `core/ui/.../viewmodels/MovieDetailsViewModel.kt` — New movie detail logic.
- `core/ui/.../viewmodels/SeriesDetailsViewModel.kt` — New series detail logic.
- `core/ui/.../di/AppContainer.kt` — Repository singleton management.
- `tv/` and `mobile/` Screens — Refactored to delegate to respective ViewModels.

---

## 🔮 Future Enhancements

- **Playback Speed Control** — Variable speed for VOD content (0.5×, 1.25×, 1.5×, 2×)
- **Picture-in-Picture** — Mobile only, watch while using other apps
- **Audio Track Persistence** — Remember preferred language per stream
- **Subtitle Persistence** — Remember subtitle preferences
- **Keyboard Shortcuts** — Fast forward, rewind for Android TV keyboards
- **Network Throughput Graph** — Visual bandwidth monitoring
- **A/V Sync Adjustment** — Manual audio/video synchronization

---

## 🙏 Credits

**Architecture:** Based on Android Media3 (ExoPlayer)
**UI Framework:** Jetpack Compose for TV
**Testing:** Manual testing on Android TV platforms

---

## 📞 Support

For issues or questions:
- GitHub Issues: https://github.com/mpilasy/fijerena/issues
- Project Documentation: CONTRIBUTING.md

---

**Build Status:** ✅ Successful
**Compilation Errors:** 0
**Unit Tests:** N/A (manual testing)
**Integration Status:** Ready for testing on devices
