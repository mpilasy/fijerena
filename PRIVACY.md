# Privacy

Fijerena is a media player for Android TV and Android phones. It does not provide or host any
content: it plays the sources you add (Xtream, Jellyfin, M3U playlists and guide feeds). This page
says what the app stores, what it sends and to whom.

## In Short

**Fijerena does not collect anything about you.** There is no account with us, no analytics, no
ads, no crash reporting and no tracking. The app has no server of its own.

| Who | What they get | When |
|---|---|---|
| **Nobody** | Your logins and passwords stay on your device, encrypted | Always |
| **Your sources** | What they need to play: your login, and the films and channels you open | When you use them |
| **TMDB** | Your TMDB key and the titles you open or search | Only if you enter your own TMDB key |
| **ESPN, NHL, MLB** | The teams and leagues you follow | Only while Sports is on |
| **YouTube** | The trailer you play | Only when you play a trailer |
| **Cloudflare** | A download request from your device's address | Only when you run the internet speed test |
| **The DNS over HTTPS service you choose** (Cloudflare, Google, Quad9 or your own) | The names of the servers the app connects to, from your device's address | Only if you turn on DNS over HTTPS |
| **Your own sync server** | Encrypted data that only your devices can read, with nothing that names you | Only if you set up live sync |

**Live sync is optional, and the server is yours.** To use live sync, you set up your own sync
server (see [code/server/README.md](code/server/README.md)). The Fijerena project does not run a sync server,
does not offer one, and never gets your sync data. Everything is encrypted end to end on your
devices before it is sent, and the server cannot read it or tell who it belongs to.

The rest of this page gives the details.

## What Stays on Your Device

- **Sources and settings:** server addresses, user names, guide sources, favourites, watch
  history, profiles and preferences, in the app's private storage.
- **Passwords and keys:** source passwords, Jellyfin sessions, a TMDB key and the live sync account key are kept in
  Android's encrypted shared preferences, whose key lives in the Android Keystore. A guide source
  that an Xtream source adds by itself is stored without the login; the login is added only when
  the guide is downloaded.
- **Profile PINs:** an optional profile PIN is kept only as a salted hash, with the profile's
  settings (and synced with them, if you use live sync).
- **Crash log:** errors are written to a log in the app's private storage, with logins and
  passwords redacted. It leaves the device only if you share it yourself.
- **No Android backup:** the app opts out of cloud backup and of device-to-device transfer. To
  move to a new device, use Settings → Sync & Backup → Back Up to a File (and Restore from a File
  on the new device), or live sync.

## What the App Sends, and Where

- **Your sources.** The app connects to the servers you add, to sign in, load catalogues, play
  streams and download guides. Images (posters, channel logos) come from the addresses those
  sources give. Jellyfin servers receive a device name and a device id (Android's `ANDROID_ID`
  for this app), as every Jellyfin client sends.
- **TMDB, only with your own key.** No TMDB key is built into the app, and without one nothing is
  sent to TMDB. If you enter one (Settings → Sources & Guide → Film and Show Details (TMDB)), the app
  asks [The Movie Database](https://www.themoviedb.org) for artwork and details of films and
  shows, sending your key and the TMDB id of the title you open. Search also sends TMDB the text
  you type (three characters or more), to find films and shows your sources don't have, and its
  People type sends what you type there (two characters or more) to find people, films and shows
  on TMDB; a child profile never does either. With TMDB Charts on (Settings → Sources & Guide, on by default), the
  app also asks TMDB for its public chart pages (trending, popular, top rated), sending only your
  key; which of those titles your sources have is worked out on the device. For an episode's
  cast, the app asks TMDB for that episode's season, sending the show's TMDB id and the season
  number (the same request that gives the episode synopses). When you open a person from a Cast
  tab or an episode's cast, the app sends TMDB that person's TMDB id; which of their titles your
  sources have is worked out on the device. When you open one of their shows there, the app also
  sends TMDB the id of that credit, to list their episodes or seasons in the show. If TMDB refuses
  the key, the app stops asking until you enter another. The key is never put in an export; with live sync it goes
  to your other devices inside the encrypted records. TMDB's own privacy policy applies to those
  requests.
- **Sports, while Sports is on** (Settings → Sources & Guide → Sports; on by default, this device
  only). The app asks ESPN, the NHL and MLB for the games of the teams and leagues that a profile
  follows (Home's Upcoming Games, the Sports section, reminders). It sends the team or league id
  and the dates, and no key. Search's Teams type sends ESPN what you type (two characters or
  more). Team logos come from the addresses in those answers. A child profile never calls these
  services. Their own privacy policies apply to those requests.
- **Live sync, only if you set it up, to a server that you run.** Live sync is off until you
  turn it on. It needs a sync server that you set up yourself (a Cloudflare Worker or a Docker
  image, see [code/server/README.md](code/server/README.md)), or one that someone you trust runs for you.
  The Fijerena project does not run a sync server, does not offer one, and has no access to any
  sync server or to your sync data. We want nothing to do with it: the data goes only from your
  devices to the server whose address you enter.

  What is sent: sources (logins included, and the Jellyfin session of a source signed in with
  Quick Connect), guide sources, settings (the TMDB key included),
  profiles, favourites, watch history, the Wishlist, the teams and leagues you follow, what each
  device plays now, and what you send to a TV.

  How it is protected: every record is encrypted on the device with AES-256-GCM, with keys
  derived (HKDF-SHA256) from an account key that only your devices hold. The server never has
  that key, so it cannot read any record. Record names, and the tags that group the records of
  one source or one profile, are keyed hashes (HMAC), so the server cannot tell what a record is. There is no account with a name, an email
  address or a password: a sync group is a random id. The server sees only what it needs to work:
  random ids, each device's model name ("SHIELD Android TV"; the names you give your devices are
  encrypted), when devices connect, and when each encrypted record changed or was deleted. As with
  any server, it also sees the network address that each device connects from. Pairing a device
  passes the account key in a QR code shown on one of your devices, or (for a TV) sealed to a
  one-time key, so the server can't read it.

- **Trailers, when you play one.** A YouTube trailer plays in the app, in YouTube's embedded player
  (Android's WebView), so YouTube receives the request. The app also asks YouTube's public oEmbed
  address for the video's title. A trailer link that is not on YouTube opens in the app that
  handles it. YouTube's privacy policy applies to those requests.
- **The internet speed test, when you run it.** Settings → About → Device Info → Test internet
  speed downloads up to 200 MB (50 MB on mobile data) from Cloudflare's speed test server
  (`speed.cloudflare.com`) for 10 seconds at most and throws it away. Cloudflare receives the
  request from your device's address, as for any website it serves; the app sends nothing else.
  Cloudflare's privacy policy applies to that request.
- **DNS over HTTPS, only if you turn it on** (Settings → This Device → DNS over HTTPS; off by
  default, this device only). To connect to a server, the app first asks a DNS service for its
  address. Usually that is your internet provider's DNS. With DNS over HTTPS on, the app asks the
  service you choose (Cloudflare, Google, Quad9, or a server whose address you type) over HTTPS
  instead. That service then receives the names of the servers the app looks up (your sources and
  their guides and images, TMDB, ESPN, the NHL, MLB, your sync server), from your device's
  address, and your internet provider does not. Names on your home network still go to your
  device's DNS. When the service cannot be reached, the app asks your device's DNS for that name.
  Remote M3U playlist downloads and YouTube trailers keep using your device's DNS. The service's
  own privacy policy applies to those requests.

Plain HTTP is allowed, because many home servers and IPTV panels don't offer HTTPS. On plain
HTTP, a login and the stream travel unencrypted between the device and that server.

## Permissions

- **Internet and network state:** to reach your sources, TMDB, the sports services, YouTube and the
  sync server.
- **Camera** (phone only): only to scan a QR code when pairing a device for live sync. Nothing
  is recorded or sent.
- **Foreground services and wake lock:** to keep playback and downloads (catalogues, guides)
  running while the screen is off.
- **Notifications, exact alarms and start at boot:** for game reminders, which ring at the game's
  time, also after the device restarts. Notifications also show what a phone sends to a TV.

## Exports

An export file holds your settings, sources (without passwords), guide sources, and the
favourites, watch history, Wishlist and followed teams and leagues of the profile in use, in plain
JSON. An Xtream source's own guide is left out, since its address carries the login; it
is added again when the source signs in after import. Guide sources you added by hand are
exported as you typed them: if one has a password in its address, so does the file. Keep export
files private.

## Contact

Questions about privacy: open an issue in the project's repository.
