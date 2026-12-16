# Fijerena Sync Server

Live sync between Fijerena devices: one ordered log of end-to-end encrypted records per account,
plus a WebSocket that tells connected devices when it grows. The server never sees your data:
record keys are HMACs and payloads ciphertext, both made on the devices. It sees only device names
and when records change. The API is below.

One TypeScript codebase, two ways to run it: a Cloudflare Worker with one Durable Object per
account, or the same worker in Docker under `workerd`, Cloudflare's open-source runtime.

## Develop and Test

```sh
npm ci
npm test         # builds, then runs the integration tests against a real workerd
npm run typecheck
```

`test/samples.test.ts` checks the server against the sample messages under
`code/core/network/src/test/resources/fixtures/sync/`, which the app's tests read too
(`SyncWireSamplesTest`), so the two sides cannot drift.

The tests start `workerd` with `workerd/config.capnp` — the self-hosted configuration — on a
temporary data directory, so they exercise exactly what the Docker image runs. The image itself
has its own opt-in tests (each container on a throwaway named volume, removed afterwards):

```sh
docker build -t fijerena-sync:test .
RUN_DOCKER_TESTS=1 npx vitest run test/docker.test.ts
```

The image is Debian slim plus the native `workerd` binary (~290 MB) — no Node at runtime.

## Deploy to Cloudflare

```sh
npx wrangler login
npx wrangler secret put SETUP_SECRET   # optional, see below
npm run deploy                         # needs your domain: see Your Own Address
```

### Your Own Address

`wrangler.toml` is a template: it names the worker `fijerena-sync` and a custom domain
`sync.example.xyz`. Copy it to `wrangler.local.toml` (not tracked), set your worker name and a domain
that is a zone of your Cloudflare account, and deploy with that file:

```sh
npx wrangler secret put SETUP_SECRET -c wrangler.local.toml
npx wrangler deploy -c wrangler.local.toml
```

A worker's Durable Object storage belongs to its name: a new name is a new, empty server. Move a
sync group between servers with **Move to another server** (see the user guide).

A `routes` entry turns the `workers_dev` address off unless `workers_dev = true` is set; the template
has only the custom domain.

## Self-Host with Docker

```yaml
services:
  fijerena-sync:
    build: ./code/server       # or a pinned image
    restart: unless-stopped
    environment:
      SETUP_SECRET: change-me  # optional, see below
    volumes:
      - ./data:/data           # Durable Object SQLite files — back this up
    ports:
      - "8787:8787"
```

Behind Nginx Proxy Manager: proxy host → `http://<host>:8787` with **Websockets Support** on.
`workerd`'s local Durable Object storage is experimental: the version is pinned in
`package-lock.json`; back up `/data` before upgrading.

## Setup Secret

When `SETUP_SECRET` is set, creating an account needs it in the `X-Setup-Secret` header, so a
server reachable from the internet can't be used by strangers. Adding devices to an existing
account (pairing) never needs it.

## API (protocol 1)

| Endpoint | Auth | Purpose |
|---|---|---|
| `GET /info` | — | `{service, protocol, setupSecretRequired, features}` — validates a server URL; `features` is `["move", "purge"]` (an older server sends none) |
| `POST /accounts` `{deviceName}` | setup secret, if set | new account and its first device → `{accountId, deviceId, deviceToken}` |
| `POST /pairings` `{purpose?}` | device | one-time pairing code, valid 10 minutes → `{code, expiresAt}`; with `{"purpose": "move"}` a move code without a time limit → `{code, expiresAt: null}` |
| `POST /pair` `{code, deviceName}` | — | adds a device with a pairing code → `{accountId, deviceId, deviceToken}` |
| `POST /changes` `{records}` | device | up to 500 records → `{head, accepted, rejected}` |
| `GET /changes?since=&limit=` | device | records after `since`, in `seq` order → `{records, head, more}`, or `410 {resync: true}` |
| `GET /ws` | device | WebSocket: `{"head": n}` on connect and after every write; `ping` → `pong` |
| `POST /handoffs` | — | opens a handoff for a device that can't scan → `{handoffId, expiresAt}` (10 minutes) |
| `POST /handoffs/:id` `{sealed, senderKey}` | device | fills it: a pairing code and the account key, sealed to the joining device's key |
| `GET /handoffs/:id` | — | `{ready: false}`, or once only `{ready: true, sealed, senderKey}` |
| `GET /devices` | device | the account's devices |
| `DELETE /devices/:id` | device | revokes a device and closes its socket (`4001`); later requests from it get `401 {error, revoked: true}` |
| `DELETE /account` | device | deletes the whole account (records, devices, pairing codes) and closes every socket → `{deleted: true}`; `409` while another device is not revoked |

Devices authenticate with `Authorization: Bearer <deviceToken>`. A record is
`{key, providerTag?, profileTag?, updatedAt, deleted, payload, cascade?}`. The payload is required on
deletions too: keys are one-way, so the encrypted payload is where devices learn which item it
was. `updatedAt` is the
device's hybrid logical clock, and a write that isn't newer than the stored version is rejected as
`stale`. A record that fails validation (payload over 64 KiB, bad fields, `updatedAt` more than a day
ahead of the server's clock) is rejected on its own as
`invalid: <why>`; the rest of the batch still applies. Only a malformed batch (not an array, over
500 records) gets `400`. A deletion with `cascade: "provider"` or `"profile"` also drops every other record with the
same tag. Tombstones are purged after 90 days; a device whose `since` falls before the purge gets
`410` and must pull again from 0.

A pairing code works once. An ordinary code expires after 10 minutes. A move code is for a device
that moves to this server with its sync group (the sync server move plan): the device can stay
closed for weeks, so the code has no time limit. It stays until a device uses it or
`DELETE /account` deletes it with the rest of the account.

## License

The sync server is licensed under the GNU Affero General Public License, version 3 or (at your
option) any later version ([AGPL-3.0-or-later](LICENSE)). If you run a modified copy as a network
service, you must offer its users the modified source. The Android apps are GPL-3.0-or-later (see
the [root LICENSE](../../LICENSE)).
