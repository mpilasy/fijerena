# Fijerena in Two Minutes

**One line:** Fijerena is a free, open-source app that turns the IPTV, Jellyfin and playlist
sources you already have into one calm TV service for the whole household, on Android TV and on
phones.

## The 30-Second Pitch

Most IPTV apps are a long list of channels on one screen. Fijerena treats your sources like a real
TV service. It puts every source you have into one catalogue, with a guide, Continue Watching,
posters and details. It knows who is watching: each person has a profile, children get their own
Home on the TV, and a PIN keeps Settings safe. And it works across the house: start a film on the phone and
send it to the TV, and your progress and favourites follow you from room to room. Your data goes
through a sync server that you host yourself, end-to-end encrypted. No ads, no tracking, no
account.

## Three Things Make It Different

1. **One household, many screens.** Live sync keeps profiles, favourites, watch history and
   settings the same on every device. Send to TV plays a film, an episode or a channel from the
   phone on the TV. A phone can stop playback on a TV, and you can type the TV's PIN on your phone
   so nobody in the room sees it.
2. **One catalogue from all your sources.** Xtream panels, Jellyfin servers and playlists show as
   one set of channels, films and shows. A title watched on one source shows as watched on the
   others. With more than one login on a panel, Fijerena picks a free one.
3. **It does the remembering.** It knows when a show you follow has a new episode, and tells you
   when a source adds a film on your wish list. It reminds you before your team's next game and
   finds the channel that shows it. Each live channel shows how long the programme on air has
   left.

## Who It Is For

- **Households that share one IPTV subscription** across a living-room TV, a bedroom TV and some
  phones.
- **Jellyfin users** who also want live TV, in one app with one remote.
- **Parents** who want a simple Home for the children on the TV and the adult controls behind a
  PIN.
- **People who care about privacy:** no account, no ads, no tracking, and sync that they host
  themselves.

## Proof Points

- **Light on old hardware.** In a measured test on the same TV emulator and source, Fijerena used
  114 MB of memory on Home, against 151 MB for a comparable open-source IPTV app, with about the
  same CPU (`docs/user/COMPARISON_PRODUCT_X.md`).
- **Runs on Android 9 and later,** on TV and phone. Tested on NVIDIA Shield, Chromecast with
  Google TV, Sony Bravia TVs and Android phones.
- **Large sources stay fast:** a guide of about 450,000 programmes loads in about 7 seconds, and
  you can search the whole guide.
- **Built for the remote:** every TV screen works with the arrows and OK, and the main screens
  show the keys that do something there.
- **Open source** (GPL-3.0), with releases on GitHub, installed with Obtainium.
- **Languages:** English, French and Malagasy.

## Questions People Ask

**Does it come with channels?** No. You bring your own source: an Xtream login from your provider,
a Jellyfin server or a playlist. Fijerena is the player, and you are responsible for the sources
that you add.

**Is it free?** Yes. No price, no ads, no subscription, no account.

**Do I need the sync server?** No. Every device works on its own. Live sync is optional, and you
host it yourself (on Cloudflare or with Docker); it sees only encrypted data.

**Does it record or download?** No. It streams, and plays catch-up from sources that keep an
archive ("Start over", "Go back 30 minutes").

**Where do I get it?** From the GitHub releases, best through Obtainium, which keeps it up to
date. See the README → Get the App.

## The Close

"If your household already pays for IPTV or runs Jellyfin, Fijerena gives you the TV service that
should have come with it: one catalogue, a profile for each person, and every screen in the house
in step, free and private."
