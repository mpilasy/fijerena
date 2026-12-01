#!/usr/bin/env python3
"""
A fake Xtream Codes panel with fixed data, for the nightly TV focus walk and other scripted checks.

Stdlib only. The data never changes: the same categories, channels, films and series with the same
ids on every start, so a walk file can name what it expects to see. Only the guide moves: its
programmes are made around the current time, so the guide is never empty.

Login: username "test", password "test". Any other login gets {"user_info": {"auth": 0}}, as a
real panel answers.

Serves:
  /player_api.php          user and server info (no action), and the actions get_live_categories,
                           get_live_streams, get_vod_categories, get_vod_streams, get_vod_info,
                           get_series_categories, get_series, get_series_info, get_short_epg and
                           get_simple_data_table (category_id filters the lists)
  /xmltv.php               the XMLTV guide of the live channels
  /live/, /movie/, /series/ stream URLs: HTTP 404, so the walks never play anything. With
                           --film-mbps, a /movie/ URL serves bytes (not a playable file) at that
                           rate instead, for slow-connection checks (Range honoured, 206); with
                           --film-file too, that file's bytes (a playable film, for a slow playback)
  /timeshift/<user>/<pass>/<minutes>/<start>/<id>.m3u8|ts and /streaming/timeshift.php?...
                           the catch-up URLs: the same answer as the live URL (404 by default)

Catch-up ("Start over", "Go back 30 minutes"): with --archive-channel <stream_id>, that live channel
keeps a 3-day archive (tv_archive 1, tv_archive_duration 3) and has no programmes in the guide, so
the app offers "Go back 30 minutes" on it. With --live-file <file.ts> too, the live URLs and the
catch-up URLs serve that MPEG-TS file's bytes (Range honoured), so the channel and its archive
play: a live or catch-up .m3u8 gets a one-segment playlist of the file.

Load tests ("--scale N"): N more live channels and N more films, 100 to a category, and a guide of
2 hours before now to 3 days after, so two apps can be compared on the same large source. The
XMLTV guide is made once at start in this mode.

Artwork ("--art"): every channel gets a logo and every film and show a poster and a backdrop, drawn
at the first request (made-up art: a colour from the title, and the title in it), so screenshots
show a full catalogue with no real artwork in them. Needs Pillow (python3-pil); the rest of the
server stays stdlib only.

Screenshots ("--showcase"): the Adult categories and their titles get neutral names (Sport,
Documentary), so screenshots for the README and the store show nothing a reader could take for
adult content. The walks keep the default data.

Usage:
  python3 tools/fake-xtream/server.py [--port 8090] [--film-mbps 30]   serve until stopped
  python3 tools/fake-xtream/server.py --archive-channel 1002 --live-file clip.ts
                                                      channel 1002 keeps an archive, has no guide,
                                                      and plays clip.ts live and from its archive
  python3 tools/fake-xtream/server.py --self-test     start on a free port, call every endpoint,
                                                      check the answers, exit 0 (pass) or 1 (fail)
"""

import argparse
import base64
import json
import os
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from xml.sax.saxutils import escape

USERNAME = "test"
PASSWORD = "test"

# A fixed "added" time (2026-01-01 00:00 UTC), so the lists are the same on every start.
ADDED = "1767225600"

LIVE_CATEGORIES = [("101", "News"), ("102", "Kids"), ("103", "Adult")]
VOD_CATEGORIES = [("201", "Drama"), ("202", "Kids"), ("203", "Adult")]
SERIES_CATEGORIES = [("301", "Drama Series"), ("302", "Kids Series")]

# (stream_id, name, category_id, epg_channel_id)
CHANNELS = [
    (1001, "World News", "101", "worldnews.fake"),
    (1002, "City News", "101", "citynews.fake"),
    (1003, "Cartoon Club", "102", "cartoonclub.fake"),
    (1004, "Story Time", "102", "storytime.fake"),
    (1005, "Late Night One", "103", "latenight1.fake"),
    (1006, "Late Night Two", "103", "latenight2.fake"),
]

# (stream_id, name, category_id, year, genre)
FILMS = [
    (2001, "The Quiet Harbour", "201", 2019, "Drama"),
    (2002, "Northern Lights", "201", 2021, "Drama"),
    (2003, "The Long Road Home", "201", 2018, "Drama"),
    (2004, "Paper Boats", "202", 2020, "Animation"),
    (2005, "The Little Robot", "202", 2022, "Animation"),
    (2006, "Forest Friends", "202", 2017, "Family"),
    (2007, "After Midnight", "203", 2016, "Thriller"),
    (2008, "Velvet Room", "203", 2015, "Thriller"),
]

# (series_id, name, category_id, year, genre)
SERIES = [
    (3001, "Harbour Town", "301", 2020, "Drama"),
    (3002, "The Firm", "301", 2022, "Drama"),
    (3003, "Space Pals", "302", 2021, "Animation"),
    (3004, "Garden Gang", "302", 2019, "Animation"),
]
SEASONS = 2
EPISODES_PER_SEASON = 3

# The guide: half-hour programmes from two hours before now to twelve hours after.
SLOT_SECONDS = 30 * 60
GUIDE_BEFORE_SECONDS = 2 * 3600
GUIDE_AFTER_SECONDS = 12 * 3600


def showcase():
    """--showcase: neutral names for the Adult categories and their titles (same ids)."""
    global LIVE_CATEGORIES, VOD_CATEGORIES, CHANNELS, FILMS
    LIVE_CATEGORIES = [(cid, "Sport" if cid == "103" else name) for cid, name in LIVE_CATEGORIES]
    VOD_CATEGORIES = [(cid, "Documentary" if cid == "203" else name) for cid, name in VOD_CATEGORIES]
    names = {1005: ("Arena Sport", "arenasport.fake"), 1006: ("Racing Live", "racinglive.fake")}
    CHANNELS = [(sid, names[sid][0], cat, names[sid][1]) if sid in names else (sid, name, cat, epg)
                for sid, name, cat, epg in CHANNELS]
    films = {2007: ("Deep Blue", "Documentary"), 2008: ("Mountain Voices", "Documentary")}
    FILMS = [(sid, films[sid][0], cat, year, films[sid][1]) if sid in films else (sid, name, cat, year, genre)
             for sid, name, cat, year, genre in FILMS]
    SHOWCASE_SHOWS.update({
        1001: ["World Today", "Business Hour", "The Interview", "Weather and Markets", "Global Desk"],
        1002: ["City Tonight", "Traffic and Weather", "Local Stories", "The Mayor's Hour", "Night Desk"],
        1003: ["Rocket Rabbits", "Doodle Town", "The Bubble Crew", "Paint Pals"],
        1004: ["Bedtime Tales", "Story Garden", "Once Upon a Moon", "Little Library"],
        1005: ["Match Day Live", "Goals of the Week", "Arena Talk", "Classic Finals"],
        1006: ["Grand Prix Replay", "Pit Lane", "Rally Weekly", "Track Stories"],
    })
    SHOWCASE_PLOTS.update({
        "The Quiet Harbour": "A fisherman's daughter comes home to a small harbour town and finds the family boat sold and her father gone.",
        "Northern Lights": "Two strangers share a long winter drive to the far north, each running from a different mistake.",
        "The Long Road Home": "After twenty years away, a retired soldier walks the length of the country to make peace with his brother.",
        "Paper Boats": "A shy boy's paper boats carry messages across the city canals, until one of them is answered.",
        "The Little Robot": "A small cleaning robot leaves the factory to find the inventor who once fixed its broken arm.",
        "Forest Friends": "A badger, a fox and a very lost hedgehog must save their wood before the first snow.",
        "Deep Blue": "A year under the ocean with the scientists who follow the great whales from pole to pole.",
        "Mountain Voices": "The last shepherds of a high mountain valley tell how their songs have kept them alive.",
        "Harbour Town": "Families, feuds and fishing boats in a coastal town where everybody knows everybody's business.",
        "The Firm": "A young lawyer joins a small family firm and learns that its oldest client is its biggest problem.",
        "Space Pals": "Three young astronauts and their talking ship explore a new planet in every episode.",
        "Garden Gang": "The insects of one back garden solve small mysteries, one flower bed at a time.",
    })


def categories(items):
    return [{"category_id": cid, "category_name": name, "parent_id": 0} for cid, name in items]


# Set by --archive-channel: this live channel keeps ARCHIVE_DAYS days of archive and has no guide.
ARCHIVE_CHANNEL = None
ARCHIVE_DAYS = 3

# Set by --art: the URL start of the artwork, from the Host the client asked for ("http://host:port").
ART = False
ART_BASE = ""
ART_CACHE = {}
ART_SIZES = {"logo": (256, 256), "poster": (400, 600), "backdrop": (1280, 720)}


def art(kind, item_id):
    """The artwork URL of [item_id] ("logo", "poster" or "backdrop"), or "" without --art."""
    return f"{ART_BASE}/art/{kind}/{item_id}.png" if ART else ""


def art_title(item_id):
    """The name of the channel, film or show [item_id], for its artwork."""
    for group in (CHANNELS, FILMS, SERIES):
        for item in group:
            if str(item[0]) == str(item_id):
                return item[1]
    return str(item_id)


def art_png(kind, item_id):
    """A PNG for art(kind, item_id): a two-colour gradient from the title, and the title in it."""
    key = (kind, str(item_id))
    if key in ART_CACHE:
        return ART_CACHE[key]
    import hashlib
    import io
    from PIL import Image, ImageDraw, ImageFont

    title = art_title(item_id)
    width, height = ART_SIZES[kind]
    digest = hashlib.sha1(title.encode()).digest()
    top = tuple(40 + b % 160 for b in digest[0:3])
    bottom = tuple(10 + b % 90 for b in digest[3:6])
    image = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(image)
    for y in range(height):
        t = y / max(1, height - 1)
        draw.line([(0, y), (width, y)], fill=tuple(int(top[i] * (1 - t) + bottom[i] * t) for i in range(3)))
    # A soft circle, so the art is not flat.
    r = int(min(width, height) * 0.45)
    cx, cy = int(width * (0.3 + digest[6] / 512)), int(height * (0.3 + digest[7] / 512))
    draw.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(255, 255, 255), width=max(2, r // 30))
    font_file = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    if kind == "logo":
        text = "".join(word[0] for word in title.split()[:2]).upper()
        size = height // 3
    else:
        text = title
        size = width // 11 if kind == "poster" else height // 9
    try:
        font = ImageFont.truetype(font_file, size)
    except OSError:
        font = ImageFont.load_default()
    lines, line = [], ""
    for word in text.split():
        trial = f"{line} {word}".strip()
        if line and draw.textlength(trial, font=font) > width * 0.85:
            lines.append(line)
            line = word
        else:
            line = trial
    lines.append(line)
    line_height = int(size * 1.2)
    y = (height - line_height * len(lines)) // 2 if kind != "poster" else int(height * 0.62)
    for text_line in lines:
        x = (width - draw.textlength(text_line, font=font)) // 2
        draw.text((x + 2, y + 2), text_line, font=font, fill=(0, 0, 0))
        draw.text((x, y), text_line, font=font, fill=(255, 255, 255))
        y += line_height
    out = io.BytesIO()
    image.save(out, "PNG")
    ART_CACHE[key] = out.getvalue()
    return ART_CACHE[key]


def live_streams(category_id):
    return [{
        "num": i,
        "name": name,
        "stream_type": "live",
        "stream_id": sid,
        "stream_icon": art("logo", sid),
        "epg_channel_id": epg_id,
        "added": ADDED,
        "category_id": cat,
        "custom_sid": "",
        "tv_archive": 1 if sid == ARCHIVE_CHANNEL else 0,
        "direct_source": "",
        "tv_archive_duration": ARCHIVE_DAYS if sid == ARCHIVE_CHANNEL else 0,
    } for i, (sid, name, cat, epg_id) in enumerate(CHANNELS, 1) if not category_id or cat == category_id]


# Set by --showcase: a made-up story for each title, so a details page reads like a real one.
SHOWCASE_PLOTS = {}
# Set by --showcase: programme names for each channel's guide, in turn, instead of "<channel> at <time>".
SHOWCASE_SHOWS = {}


def plot(name):
    return SHOWCASE_PLOTS.get(name, f"{name} is a title of the fake test source.")


def vod_streams(category_id):
    return [{
        "num": i,
        "name": name,
        "stream_type": "movie",
        "stream_id": sid,
        "stream_icon": art("poster", sid),
        "rating": "7",
        "rating_5based": 3.5,
        "added": ADDED,
        "category_id": cat,
        "container_extension": "mp4",
        "custom_sid": "",
        "direct_source": "",
        "plot": plot(name),
        "genre": genre,
        "release_date": f"{year}-01-01",
    } for i, (sid, name, cat, year, genre) in enumerate(FILMS, 1) if not category_id or cat == category_id]


def vod_info(vod_id):
    film = next((f for f in FILMS if str(f[0]) == str(vod_id)), None)
    if film is None:
        return []
    sid, name, _, year, genre = film
    return {
        "info": {
            "name": name,
            "movie_image": art("poster", sid),
            "cover_big": art("poster", sid),
            "backdrop_path": [art("backdrop", sid)] if ART else [],
            "plot": plot(name),
            "cast": "",
            "director": "",
            "genre": genre,
            "release_date": f"{year}-01-01",
            "rating": "7",
            "duration_secs": 5400,
            "duration": "01:30:00",
            "youtube_trailer": "",
            "video": [],
            "audio": [],
        },
        "movie_data": {
            "stream_id": sid,
            "name": name,
            "added": ADDED,
            "container_extension": "mp4",
            "custom_sid": "",
            "direct_source": "",
        },
    }


def series_list(category_id):
    return [{
        "num": i,
        "name": name,
        "series_id": sid,
        "cover": art("poster", sid),
        "plot": plot(name),
        "cast": "",
        "director": "",
        "genre": genre,
        "releaseDate": f"{year}-01-01",
        "last_modified": ADDED,
        "rating": "7",
        "rating_5based": 3.5,
        "backdrop_path": [art("backdrop", sid)] if ART else [],
        "youtube_trailer": "",
        "episode_run_time": "25",
        "category_id": cat,
    } for i, (sid, name, cat, year, genre) in enumerate(SERIES, 1) if not category_id or cat == category_id]


def episode_id(series_id, season, number):
    # 3001, season 2, episode 3 -> "300123": stable and unique across the series.
    return f"{series_id}{season}{number}"


def series_info(series_id):
    show = next((s for s in SERIES if str(s[0]) == str(series_id)), None)
    if show is None:
        return []
    sid, name, cat, year, genre = show
    episodes = {}
    for season in range(1, SEASONS + 1):
        episodes[str(season)] = [{
            "id": episode_id(sid, season, number),
            "episode_num": number,
            "title": f"{name} - S{season:02d}E{number:02d} - Episode {number}",
            "container_extension": "mp4",
            "season": season,
            "added": ADDED,
            "custom_sid": "",
            "direct_source": "",
            "info": {
                "name": f"Episode {number}",
                "plot": f"Season {season}, episode {number} of {name}.",
                "air_date": f"{year + season - 1}-0{number}-01",
                "movie_image": art("backdrop", sid),
                "duration_secs": 1500,
                "duration": "00:25:00",
            },
        } for number in range(1, EPISODES_PER_SEASON + 1)]
    return {
        "seasons": [{
            "season_number": season,
            "name": f"Season {season}",
            "episode_count": EPISODES_PER_SEASON,
            "cover": art("poster", sid),
            "air_date": f"{year + season - 1}-01-01",
            "overview": "",
            "id": sid * 10 + season,
        } for season in range(1, SEASONS + 1)],
        "info": {
            "name": name,
            "cover": art("poster", sid),
            "backdrop_path": [art("backdrop", sid)] if ART else [],
            "plot": plot(name),
            "cast": "",
            "director": "",
            "genre": genre,
            "release_date": f"{year}-01-01",
            "rating": "7",
            "rating_5based": 3.5,
            "backdrop_path": [],
            "youtube_trailer": "",
            "episode_run_time": "25",
            "category_id": cat,
        },
        "episodes": episodes,
    }


def programmes(now=None):
    """(channel, start, stop, title) for every channel, in half-hour slots around [now]."""
    now = int(now if now is not None else time.time())
    first = (now - GUIDE_BEFORE_SECONDS) // SLOT_SECONDS * SLOT_SECONDS
    last = now + GUIDE_AFTER_SECONDS
    out = []
    for sid, name, _, epg_id in CHANNELS:
        if sid == ARCHIVE_CHANNEL:
            # No guide, so the app offers "Go back 30 minutes" instead of "Start over".
            continue
        start = first
        while start < last:
            # The title follows the slot's clock time, so the same slot has the same title every day.
            slot = datetime.fromtimestamp(start, timezone.utc).strftime("%H:%M")
            shows = SHOWCASE_SHOWS.get(sid)
            title = shows[(start // SLOT_SECONDS) % len(shows)] if shows else f"{name} at {slot}"
            out.append((sid, epg_id, start, start + SLOT_SECONDS, title))
            start += SLOT_SECONDS
    return out


def b64(text):
    return base64.b64encode(text.encode()).decode()


def epg_listings(stream_id, limit=None):
    now = time.time()
    rows = [p for p in programmes(now) if str(p[0]) == str(stream_id) and p[3] > now]
    if limit:
        rows = rows[:limit]
    return {"epg_listings": [{
        "id": f"{sid}{start}",
        "epg_id": epg_id,
        "title": b64(title),
        "lang": "en",
        "start": datetime.fromtimestamp(start, timezone.utc).strftime("%Y-%m-%d %H:%M:%S"),
        "end": datetime.fromtimestamp(stop, timezone.utc).strftime("%Y-%m-%d %H:%M:%S"),
        "description": b64(f"{title}, on the fake test source."),
        "channel_id": epg_id,
        "start_timestamp": str(start),
        "stop_timestamp": str(stop),
        "now_playing": 1 if start <= now < stop else 0,
        "has_archive": 0,
    } for sid, epg_id, start, stop, title in rows]}


# Set by --scale: the XMLTV text, made once, because a large guide takes seconds to build.
XMLTV_CACHE = None


def scale(count):
    """Adds [count] live channels and [count] films, 100 to a category, and a 3-day guide."""
    global GUIDE_AFTER_SECONDS
    for i in range(count):
        cat = str(1100 + i // 100)
        if i % 100 == 0:
            LIVE_CATEGORIES.append((cat, f"Load Channels {i // 100 + 1}"))
            VOD_CATEGORIES.append((str(1200 + i // 100), f"Load Films {i // 100 + 1}"))
        CHANNELS.append((10000 + i, f"Load Channel {i + 1}", cat, f"load{i + 1}.fake"))
        FILMS.append((20000 + i, f"Load Film {i + 1}", str(1200 + i // 100), 2000 + i % 25, "Drama"))
    GUIDE_AFTER_SECONDS = 3 * 24 * 3600


def xmltv():
    if XMLTV_CACHE is not None:
        return XMLTV_CACHE
    def fmt(t):
        return datetime.fromtimestamp(t, timezone.utc).strftime("%Y%m%d%H%M%S +0000")

    lines = ['<?xml version="1.0" encoding="UTF-8"?>', '<tv generator-info-name="fake-xtream">']
    for _, name, _, epg_id in CHANNELS:
        lines.append(f'  <channel id="{escape(epg_id)}"><display-name>{escape(name)}</display-name></channel>')
    for _, epg_id, start, stop, title in programmes():
        lines.append(
            f'  <programme start="{fmt(start)}" stop="{fmt(stop)}" channel="{escape(epg_id)}">'
            f'<title lang="en">{escape(title)}</title>'
            f'<desc lang="en">{escape(title)}, on the fake test source.</desc></programme>'
        )
    lines.append("</tv>")
    return "\n".join(lines) + "\n"


def server_info(host):
    hostname, _, port = host.partition(":")
    now = int(time.time())
    return {
        "user_info": {
            "username": USERNAME, "password": PASSWORD, "message": "", "auth": 1, "status": "Active",
            # 2099-01-01: never expires.
            "exp_date": "4070908800", "is_trial": "0", "active_cons": "0",
            "created_at": ADDED, "max_connections": "2",
            "allowed_output_formats": ["m3u8", "ts"],
        },
        "server_info": {
            "url": hostname, "port": port or "80", "https_port": "", "server_protocol": "http",
            "rtmp_port": "", "timezone": "UTC", "timestamp_now": now,
            "time_now": datetime.fromtimestamp(now, timezone.utc).strftime("%Y-%m-%d %H:%M:%S"),
        },
    }


def api(action, q, host):
    cat = q.get("category_id")
    answers = {
        None: lambda: server_info(host),
        "get_live_categories": lambda: categories(LIVE_CATEGORIES),
        "get_live_streams": lambda: live_streams(cat),
        "get_vod_categories": lambda: categories(VOD_CATEGORIES),
        "get_vod_streams": lambda: vod_streams(cat),
        "get_vod_info": lambda: vod_info(q.get("vod_id")),
        "get_series_categories": lambda: categories(SERIES_CATEGORIES),
        "get_series": lambda: series_list(cat),
        "get_series_info": lambda: series_info(q.get("series_id")),
        "get_short_epg": lambda: epg_listings(q.get("stream_id"), int(q.get("limit", 4))),
        "get_simple_data_table": lambda: epg_listings(q.get("stream_id")),
    }
    return answers.get(action, lambda: [])()


# Set by --film-mbps: /movie/ URLs serve bytes at this many megabits per second (0: 404).
FILM_MBPS = 0.0
FILM_SIZE = 2 * 1024 * 1024 * 1024  # what a /movie/ URL claims to hold
FILM_FILE = None  # set by --film-file: a real file to serve instead of zeros
FILM_CHUNK = 64 * 1024
LIVE_FILE = None  # set by --live-file: an MPEG-TS file the live and catch-up URLs serve


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def send_film(self):
        """Bytes at FILM_MBPS from the Range start (206) or from 0 (200), until the client stops."""
        size = os.path.getsize(FILM_FILE) if FILM_FILE else FILM_SIZE
        start = 0
        rng = self.headers.get("Range", "")
        if rng.startswith("bytes="):
            start = int(rng[6:].split("-")[0] or 0)
        self.send_response(206 if rng else 200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Content-Length", str(size - start))
        if rng:
            self.send_header("Content-Range", f"bytes {start}-{size - 1}/{size}")
        self.send_header("Accept-Ranges", "bytes")
        self.end_headers()
        if self.command == "HEAD":
            return
        zeros = b"\0" * FILM_CHUNK
        source = open(FILM_FILE, "rb") if FILM_FILE else None
        if source:
            source.seek(start)
        bytes_per_second = FILM_MBPS * 1_000_000 / 8
        began = time.monotonic()
        sent = 0
        try:
            while start + sent < size:
                chunk = source.read(FILM_CHUNK) if source else zeros[: size - start - sent]
                if not chunk:
                    break
                self.wfile.write(chunk)
                sent += len(chunk)
                ahead = sent / bytes_per_second - (time.monotonic() - began)
                if ahead > 0:
                    time.sleep(ahead)
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            if source:
                source.close()
        self.close_connection = True

    def send_live(self, path):
        """LIVE_FILE for a live or catch-up URL: a one-segment HLS playlist of it for .m3u8, its bytes else."""
        if path.endswith(".m3u8"):
            # A catch-up path names its window in minutes; a live channel gets an hour.
            parts = path.split("/")
            minutes = int(parts[4]) if parts[1] == "timeshift" and parts[4].isdigit() else 60
            seconds = minutes * 60
            playlist = (
                "#EXTM3U\n#EXT-X-VERSION:3\n"
                f"#EXT-X-TARGETDURATION:{seconds}\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n"
                f"#EXTINF:{seconds}.0,\n/fake-media/live.ts\n#EXT-X-ENDLIST\n"
            )
            self.send(200, playlist, "application/vnd.apple.mpegurl")
            return
        size = os.path.getsize(LIVE_FILE)
        start = 0
        rng = self.headers.get("Range", "")
        if rng.startswith("bytes="):
            start = int(rng[6:].split("-")[0] or 0)
        self.send_response(206 if rng else 200)
        self.send_header("Content-Type", "video/mp2t")
        self.send_header("Content-Length", str(size - start))
        if rng:
            self.send_header("Content-Range", f"bytes {start}-{size - 1}/{size}")
        self.send_header("Accept-Ranges", "bytes")
        self.end_headers()
        if self.command == "HEAD":
            return
        try:
            with open(LIVE_FILE, "rb") as source:
                source.seek(start)
                while chunk := source.read(FILM_CHUNK):
                    self.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass
        self.close_connection = True

    def is_stream(self, path, q):
        """Whether [path] is a live URL, a catch-up URL (either form) or the playlist's segment."""
        login = f"/{USERNAME}/{PASSWORD}/"
        return (
            path.startswith("/live" + login)
            or path.startswith("/timeshift" + login)
            or (path == "/streaming/timeshift.php" and q.get("username") == USERNAME and q.get("password") == PASSWORD)
            or path == "/fake-media/live.ts"
        )

    def send(self, code, body, ctype="application/json"):
        if not isinstance(body, (bytes, str)):
            body = json.dumps(body)
        if isinstance(body, str):
            body = body.encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        url = urllib.parse.urlparse(self.path)
        q = {k: v[0] for k, v in urllib.parse.parse_qs(url.query).items()}
        authed = q.get("username") == USERNAME and q.get("password") == PASSWORD
        host = self.headers.get("Host", "localhost")
        if ART:
            global ART_BASE
            ART_BASE = f"http://{host}"
        if url.path == "/player_api.php":
            self.send(200, api(q.get("action"), q, host) if authed else {"user_info": {"auth": 0}})
        elif url.path == "/xmltv.php":
            if authed:
                self.send(200, xmltv(), "application/xml; charset=utf-8")
            else:
                self.send(401, "unauthorized", "text/plain")
        elif ART and url.path.startswith("/art/"):
            parts = url.path.split("/")  # ["", "art", kind, "<id>.png"]
            if len(parts) == 4 and parts[2] in ART_SIZES and parts[3].endswith(".png"):
                self.send(200, art_png(parts[2], parts[3][:-4]), "image/png")
            else:
                self.send(404, {"error": "not found"})
        elif FILM_MBPS > 0 and url.path.startswith(f"/movie/{USERNAME}/{PASSWORD}/"):
            self.send_film()
        elif LIVE_FILE and self.is_stream(url.path, q):
            self.send_live(url.path)
        else:
            # Stream URLs included: the walks never play anything.
            self.send(404, {"error": "not found"})

    def log_message(self, fmt, *args):
        print(f"{self.address_string()} {fmt % args}", flush=True)


def self_test():
    """Starts the server on a free port, calls every endpoint and checks the answers."""
    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    server.RequestHandlerClass.log_message = lambda *args: None
    threading.Thread(target=server.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{server.server_address[1]}"
    failures = []

    def get(path, **params):
        query = urllib.parse.urlencode({"username": USERNAME, "password": PASSWORD, **params})
        try:
            with urllib.request.urlopen(f"{base}{path}?{query}") as answer:
                return answer.status, answer.read().decode()
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode()

    def check(what, ok):
        print(f"{'ok  ' if ok else 'FAIL'} {what}")
        if not ok:
            failures.append(what)

    def api_json(**params):
        status, body = get("/player_api.php", **params)
        return json.loads(body) if status == 200 else None

    info = api_json()
    check("login: auth 1, Active, far expiry", info["user_info"]["auth"] == 1
          and info["user_info"]["status"] == "Active" and int(info["user_info"]["exp_date"]) > time.time() + 10 * 365 * 86400)
    check("login: server_info has a port", info["server_info"]["port"] == str(server.server_address[1]))
    status, body = get("/player_api.php", password="wrong")
    check("wrong password: auth 0", json.loads(body) == {"user_info": {"auth": 0}})

    for action, count, names in (("get_live_categories", 3, {"Kids", "Adult"}),
                                 ("get_vod_categories", 3, {"Kids", "Adult"}),
                                 ("get_series_categories", 2, {"Kids Series"})):
        rows = api_json(action=action)
        check(f"{action}: {count} categories with {sorted(names)}",
              len(rows) == count and names <= {r["category_name"] for r in rows})

    live = api_json(action="get_live_streams")
    check("get_live_streams: 6 channels with an epg_channel_id", len(live) == 6 and all(r["epg_channel_id"] for r in live))
    check("get_live_streams?category_id=102: the 2 kids' channels",
          len(api_json(action="get_live_streams", category_id="102")) == 2)
    films = api_json(action="get_vod_streams")
    check("get_vod_streams: 8 films", len(films) == 8 and all(r["stream_type"] == "movie" for r in films))
    shows = api_json(action="get_series")
    check("get_series: 4 series", len(shows) == 4)

    film = api_json(action="get_vod_info", vod_id="2004")
    check("get_vod_info 2004: Paper Boats, mp4", film["info"]["name"] == "Paper Boats"
          and film["movie_data"]["container_extension"] == "mp4")
    check("get_vod_info of an unknown id: []", api_json(action="get_vod_info", vod_id="9") == [])
    show = api_json(action="get_series_info", series_id="3003")
    check("get_series_info 3003: 2 seasons of 3 episodes", len(show["seasons"]) == 2
          and all(len(show["episodes"][s]) == 3 for s in ("1", "2")))
    all_ids = [e["id"] for s in SERIES for eps in series_info(s[0])["episodes"].values() for e in eps]
    check("episode ids are unique", len(all_ids) == len(set(all_ids)))

    short = api_json(action="get_short_epg", stream_id="1001", limit="4")
    check("get_short_epg 1001: 4 programmes, the first on now", len(short["epg_listings"]) == 4
          and short["epg_listings"][0]["now_playing"] == 1)

    status, body = get("/xmltv.php")
    tv = ET.fromstring(body)
    now = time.time()

    def epoch(text):
        return datetime.strptime(text, "%Y%m%d%H%M%S %z").timestamp()

    playing = {p.get("channel") for p in tv.iter("programme") if epoch(p.get("start")) <= now < epoch(p.get("stop"))}
    check("xmltv.php: 6 channels", status == 200 and len(tv.findall("channel")) == 6)
    check("xmltv.php: every channel has a programme on now", playing == {c[3] for c in CHANNELS})
    status, _ = get("/xmltv.php", password="wrong")
    check("xmltv.php with a wrong password: 401", status == 401)

    status, _ = get(f"/live/{USERNAME}/{PASSWORD}/1001.m3u8")
    check("a stream URL: 404 (no playback)", status == 404)
    status, _ = get(f"/timeshift/{USERNAME}/{PASSWORD}/36/2026-01-01:10-00/1001.m3u8")
    check("a catch-up URL: 404, as the live URL", status == 404)

    # --archive-channel: one channel with an archive and no guide.
    global ARCHIVE_CHANNEL
    ARCHIVE_CHANNEL = 1002
    live = {r["stream_id"]: r for r in api_json(action="get_live_streams")}
    check("--archive-channel 1002: tv_archive 1, 3 days", live[1002]["tv_archive"] == 1
          and live[1002]["tv_archive_duration"] == 3 and live[1001]["tv_archive"] == 0)
    check("--archive-channel 1002: no programmes for it",
          api_json(action="get_short_epg", stream_id="1002")["epg_listings"] == []
          and all(p[0] != 1002 for p in programmes()))
    ARCHIVE_CHANNEL = None

    server.shutdown()
    print("PASS" if not failures else f"FAILED: {len(failures)} checks")
    return 0 if not failures else 1


def main():
    parser = argparse.ArgumentParser(description="A fake Xtream panel with fixed data.")
    parser.add_argument("--port", type=int, default=8090)
    parser.add_argument("--self-test", action="store_true", help="check every endpoint, then exit")
    parser.add_argument("--film-mbps", type=float, default=0, help="serve /movie/ URLs as bytes at this rate (slow-connection checks)")
    parser.add_argument("--film-file", help="with --film-mbps: serve this file's bytes (a playable film)")
    parser.add_argument("--archive-channel", type=int,
                        help="this live stream_id keeps a 3-day archive and has no guide (Go back 30 minutes)")
    parser.add_argument("--live-file", help="an MPEG-TS file the live and catch-up URLs serve (else 404)")
    parser.add_argument("--art", action="store_true",
                        help="give every channel a logo and every film and show a poster and a backdrop (needs Pillow)")
    parser.add_argument("--showcase", action="store_true",
                        help="neutral names for the Adult categories and their titles (screenshots)")
    parser.add_argument("--scale", type=int, default=0,
                        help="add this many live channels and films and a 3-day guide (load tests)")
    args = parser.parse_args()
    global FILM_MBPS, FILM_FILE, ARCHIVE_CHANNEL, LIVE_FILE
    FILM_MBPS = args.film_mbps
    FILM_FILE = args.film_file
    ARCHIVE_CHANNEL = args.archive_channel
    LIVE_FILE = args.live_file
    global ART
    ART = args.art
    if args.showcase:
        showcase()
    if args.scale > 0:
        global XMLTV_CACHE
        scale(args.scale)
        XMLTV_CACHE = xmltv()
    if args.self_test:
        sys.exit(self_test())
    print(f"Fake Xtream panel on :{args.port} (login {USERNAME}/{PASSWORD})", flush=True)
    ThreadingHTTPServer(("0.0.0.0", args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
