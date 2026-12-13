# Fijerena Documentation

The documents in this folder describe how the apps work today, in two folders: `user/` for people
who use the apps, `developer/` for people who build or change them. The project's front page is the
[README](../README.md), and the rules for changes are in [CONTRIBUTING.md](../CONTRIBUTING.md). To
report a security problem, see [SECURITY.md](../.github/SECURITY.md). Everyone who takes part
follows the [Code of Conduct](../.github/CODE_OF_CONDUCT.md).

## For Users (`user/`)

| Document | Contents |
|----------|----------|
| [USER_GUIDE.md](user/USER_GUIDE.md) | How to start with the apps, in plain words, with links into FEATURES.md |
| [FEATURES.md](user/FEATURES.md) | The full reference: every feature, setting and theme in detail |
| [RELEASE_NOTES.md](user/RELEASE_NOTES.md) | What changed in each version |
| [TERMS.md](user/TERMS.md) | Terms of Use (the same text as in the app) |
| [PITCH.md](user/PITCH.md) | Fijerena in two minutes |
| [COMPARISON_PRODUCT_X.md](user/COMPARISON_PRODUCT_X.md) | Fijerena beside another open-source IPTV app, with measured resource use |
| [screenshots/](user/screenshots/README.md) | Six screens of each app |

## For Developers (`developer/`)

| Document | Contents |
|----------|----------|
| [DEVELOPING.md](developer/DEVELOPING.md) | Build, install, checks, CI, tech stack, project structure, known issues |
| [RUN_GUIDE.md](developer/RUN_GUIDE.md) | Build, install, deploy, backup/restore, debugging, focus walks and releasing for TV and phone |
| [DESIGN.md](developer/DESIGN.md) | System design: module graph, domain model, player system, EPG architecture, theme system, screen inventory |
| [NAVIGATION_GUIDE.md](developer/NAVIGATION_GUIDE.md) | Type-safe navigation, screen definitions, flow diagrams, TV focus handling |
| [DATABASE_SCHEMA.md](developer/DATABASE_SCHEMA.md) | All Room databases and SharedPreferences. **Update it in the same commit as any migration** (CONTRIBUTING.md → Schema Changes) |
| [EPG_GUIDE.md](developer/EPG_GUIDE.md) | EPG pipeline: ingestion, indexer, workers, TV Guide grid, Search the guide, settings, file inventory |
| [EPG_INDEX_STORAGE.md](developer/EPG_INDEX_STORAGE.md) | Why the EPG index grew to 87% dead space, the PRAGMA/Requery traps behind it, and how to read DB state from a file header |
| [DCO](developer/DCO) | Developer Certificate of Origin for sign-offs |
| [plans/](plans/README.md) | Open plans for multi-phase work (CONTRIBUTING.md → Plans) |
| [code/server/README.md](../code/server/README.md) | Live sync server: develop, deploy, self-host, API |
