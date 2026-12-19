# Fijerena in Two Minutes

Fijerena is a free, open-source app for Android TV and Android phones. It plays the sources that
you already have: IPTV services with an Xtream login, Jellyfin servers, playlists, SMB shares and video files on your phone. It puts all
your sources into one catalogue of channels, films and shows, with a guide, Continue Watching,
posters and details. The app has no ads and no tracking, and you need no account.

## What It Does

Most IPTV apps show a long list of channels on one screen. Fijerena is made for a household with
several people and several screens.

Each person has a profile. Children get their own Home on the TV, and a PIN protects Settings.

Live sync keeps profiles, favourites, watch history and settings the same on every device. The data
goes through a sync server that you host yourself, and it is encrypted end to end. With Send to
TV, you pick a film, an episode or a channel on the phone, and it plays on the TV. A phone can also
stop playback on a TV. When the TV asks for a PIN, you can type it on your phone, so nobody in the
room sees it.

Xtream panels, Jellyfin servers and playlists show as one set of channels, films and shows. When
you watch a title on one Xtream source, it shows as watched on the profile's other Xtream sources too. When a panel has
more than one login, Fijerena picks a login that is free.

The app tells you when a show that you follow has a new episode, and when a source adds a film from
your wishlist. It reminds you before your team's next game and finds the channel that shows the
game. Each live channel shows the time left of the programme on air.

On the TV, every screen works with the arrow keys and OK. The main screens show which keys do
something there. The app is in English, French and Malagasy.

## Who It Is For

- Households that share one IPTV subscription across a living-room TV, a bedroom TV and some
  phones.
- Jellyfin users who also want live TV, in one app with one remote.
- Parents who want a separate Home for the children on the TV, with the adult controls behind a
  PIN.
- People who care about privacy. The app needs no account and has no ads and no tracking. They
  host the sync server themselves.

## Measured Numbers and Devices

We measured both apps on the same TV emulator with the same source. On Home, Fijerena used 114 MB
of memory. A comparable open-source IPTV app used 151 MB. The CPU use was about the same. The
details are in the [comparison](COMPARISON_PRODUCT_X.md).

Large sources stay fast. A guide of about 450,000 programmes loads in about 7 seconds, and you can
search the whole guide.

The app runs on Android 9 and later, on TV and phone. It is tested on NVIDIA Shield, Chromecast
with Google TV, Sony Bravia TVs and Android phones.

Fijerena is open source under the GPL-3.0. The releases are on GitHub, and you install them with
Obtainium.

## Questions People Ask

**Does it come with channels?** No. You bring your own source: an Xtream login from your provider,
a Jellyfin server, a playlist, an SMB share with your own video files or, on a phone, video files on the phone. Fijerena is the player, and you are responsible for the sources
that you add.

**Is it free?** Yes. There is no price, no subscription and no account, and the app has no ads.

**Do I need the sync server?** No. Every device works on its own. Live sync is optional, and you
host the server yourself, on Cloudflare or with Docker. The server sees only encrypted data.

**Does it record or download?** No. It streams. It also plays catch-up from sources that keep an
archive, for example with "Start over" and "Go back 30 minutes".

**Where do I get it?** From the GitHub releases. Obtainium is the best way, because it keeps the
app up to date. See [Get the App](../../README.md#get-the-app) in the README.
