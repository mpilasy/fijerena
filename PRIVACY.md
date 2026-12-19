# Privacy

Fijerena is a media player for Android TV and Android phones. It does not provide or host any
content. It plays the sources that you add: Xtream, Jellyfin, M3U playlists, SMB shares, video files on the phone and guide feeds. This
page says what the app stores, what it sends and to whom.

## In Short

Fijerena does not collect anything about you. There is no account with us, and the app has no
analytics, no ads, no crash reporting and no tracking. The app has no server of its own.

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

Live sync is optional. To use it, you set up your own sync server, as
[code/server/README.md](code/server/README.md) explains. The Fijerena project does not run a sync
server, does not offer one, and never gets your sync data. Your devices encrypt all the data end
to end before they send it. The server cannot read the data or tell who it belongs to.

The rest of this page gives the details.

## What Stays on Your Device

- The app's private storage holds your sources and settings: server addresses, user names, guide
  sources, favourites, watch history, profiles and preferences.
- Source passwords (the login of an SMB share too), Jellyfin sessions, a TMDB key and the live sync account key are in Android's
  encrypted shared preferences. The key of those preferences is in the Android Keystore. A guide
  source that an Xtream source adds by itself is stored without the login. The app adds the login
  only when it downloads the guide.
- An optional profile PIN is kept only as a salted hash, with the settings of the profile. If you
  use live sync, the PIN hash is synced with those settings.
- The app writes errors to a crash log in its private storage, with logins and passwords redacted.
  The log leaves the device only if you share it yourself.
- The app opts out of Android cloud backup and of device-to-device transfer. To move to a new
  device, use Settings → Sync & Backup → Back Up to a File, then Restore from a File on the new
  device. You can also use live sync.

## What the App Sends, and Where

- The app connects to the servers of your sources, to sign in, load catalogues, play streams and
  download guides. For an SMB share it connects to the host that you entered, usually on your own
  network. Video folders and an M3U file on the phone (Local media) are read on the phone and are
  never sent, synced or exported. Images such as posters and channel logos come from the addresses that your
  sources give. Jellyfin servers receive a device name and a device id, as every Jellyfin client
  sends. The device id is Android's `ANDROID_ID` for this app.
- The app contacts TMDB only with your own key. No TMDB key is built into the app. Without a key,
  the app sends nothing to TMDB. You can enter a key in Settings → Sources & Guide → Film and Show
  Details (TMDB). Then the app asks [The Movie Database](https://www.themoviedb.org) for artwork and
  details of films and shows. It sends your key and the TMDB id of the title that you open.
  - Search also sends TMDB the text that you type, when it has three characters or more. This finds
    films and shows that your sources do not have.
  - The People type of Search sends what you type there to TMDB, when it has two characters or more.
    This finds people, films and shows on TMDB.
  - A child profile never sends either search to TMDB.
  - TMDB Charts is in Settings → Sources & Guide and is on by default. When it is on, the app also
    asks TMDB for its public chart pages: trending, popular and top rated. It sends only your key.
    The device itself finds which of those titles your sources have.
  - For the cast of an episode, the app asks TMDB for the season of that episode. It sends the TMDB
    id of the show and the season number. This is the same request that gives the episode synopses.
  - When you open a person from a Cast tab or from the cast of an episode, the app sends TMDB the
    TMDB id of that person. The device itself finds which of their titles your sources have. When
    you open one of their shows there, the app also sends TMDB the id of that credit, to list their
    episodes or seasons in the show.
  - If TMDB refuses the key, the app stops asking until you enter another key.
  - The key is never put in an export. With live sync, the key goes to your other devices inside the
    encrypted records.

  TMDB's own privacy policy applies to those requests.

- The app contacts the sports services only while Sports is on. Sports is in Settings → Sources &
  Guide → Sports. It is on by default and applies to this device only. The app asks ESPN, the NHL
  and MLB for the games of the teams and leagues that a profile follows. Home's Upcoming Games, the
  Sports section and the reminders show these games. The app sends the team or league id and the
  dates, and no key. The Teams type of Search sends ESPN what you type, when it has two characters
  or more. Team logos come from the addresses in those answers. A child profile never calls these
  services. Their own privacy policies apply to those requests.
- Live sync sends data only if you set it up, and only to a server that you run. Live sync is off
  until you turn it on. It needs a sync server that you set up yourself as a Cloudflare Worker or a
  Docker image, or one that someone you trust runs for you.
  [code/server/README.md](code/server/README.md) explains the setup. The Fijerena project does not
  run a sync server, does not offer one, and has no access to any sync server or to your sync data.
  We want nothing to do with it: the data goes only from your devices to the server whose address
  you enter.

  What is sent: sources with their logins, guide sources, settings with the TMDB key, profiles,
  favourites, watch history, the Wishlist, the teams and leagues you follow, what each device plays
  now, and what you send to a TV. For a source signed in with Quick Connect, the Jellyfin session is
  sent too.

  How it is protected: the device encrypts every record with AES-256-GCM. The keys come from an
  account key with HKDF-SHA256, and only your devices hold the account key. The server never has
  that key, so it cannot read any record. Record names are keyed hashes (HMAC). So are the tags that
  group the records of one source or one profile. Thus the server cannot tell what a record is.
  There is no account with a name, an email address or a password. A sync group is a random id. The
  server sees only what it needs to work: random ids, the model name of each device (for example
  "SHIELD Android TV"), when devices connect, and when each encrypted record changed or was deleted.
  The names that you give your devices are encrypted. As with any server, it also sees the network
  address that each device connects from. To pair a device, the app shows the account key in a QR
  code on one of your devices. For a TV, the app sends the account key sealed to a one-time key. In
  both cases, the server cannot read the account key.

- The app contacts YouTube only when you play a trailer. A YouTube trailer plays in the app, in
  YouTube's embedded player. That player uses Android's WebView. YouTube receives the request. The
  app also asks YouTube's public oEmbed address for the video's title. A trailer link that is not on
  YouTube opens in the app that handles it. YouTube's privacy policy applies to those requests.
- The app runs the internet speed test only when you start it. Settings → About → Device Info → Test
  internet speed downloads up to 200 MB from `speed.cloudflare.com`, the speed test server of
  Cloudflare. On mobile data or another metered connection the limit is 50 MB. The download stops after 10 seconds at most, and
  the app throws the data away. Cloudflare receives the request from your device's address, as for
  any website it serves. The app sends nothing else. Cloudflare's privacy policy applies to that
  request.
- The app uses DNS over HTTPS only if you turn it on. The switch is in Settings → This Device → DNS
  over HTTPS. It is off by default and applies to this device only. To connect to a server, the app
  first asks a DNS service for the address of that server. Usually that is your internet provider's
  DNS. With DNS over HTTPS on, the app asks the service that you choose over HTTPS instead. You can
  choose Cloudflare, Google, Quad9, or a server whose address you type. That service then receives
  the names of the servers that the app looks up, from your device's address. These are your sources
  and their guides and images, TMDB, ESPN, the NHL, MLB and your sync server. Your internet provider
  does not receive these names. Names on your home network still go to your device's DNS. When the
  service cannot be reached, the app asks your device's DNS for that name. Remote M3U playlist
  downloads and YouTube trailers keep using your device's DNS. The service's own privacy policy
  applies to those requests.

Plain HTTP is allowed, because many home servers and IPTV panels don't offer HTTPS. On plain
HTTP, a login and the stream travel unencrypted between the device and that server.

## Permissions

| Permission | Why the app uses it |
|---|---|
| Internet and network state | To reach your sources, TMDB, the sports services, YouTube and the sync server. |
| Camera, phone only | Only to scan a QR code when you pair a device for live sync. Nothing is recorded or sent. |
| Foreground services and wake lock | To keep playback and downloads of catalogues and guides running while the screen is off. |
| Notifications, exact alarms and start at boot | For game reminders, which ring at the time of the game, also after the device restarts. Notifications also show what a phone sends to a TV. |

## Exports

An export file holds your settings, sources (without passwords), guide sources, and the
favourites, watch history, Wishlist and followed teams and leagues of the profile in use, in plain
JSON. The export leaves out the own guide of an Xtream source, because the guide address carries
the login. The app adds that guide again when the source signs in after the import. Guide sources you added by hand are
exported as you typed them: if one has a password in its address, so does the file. Keep export
files private.

## Contact

Questions about privacy: open an issue in the project's repository.
