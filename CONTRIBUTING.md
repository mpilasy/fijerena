# Contributing to Fijerena

The rules for changes to Fijerena. Read this file before you change the code, with the documents in `docs/` ([index](docs/README.md)). The reasons for many rules are in [DEVELOPING.md → Background to the Rules](docs/developer/DEVELOPING.md#background-to-the-rules).
Everyone who takes part follows the [Code of Conduct](.github/CODE_OF_CONDUCT.md). Report a security problem in private, as [SECURITY.md](.github/SECURITY.md) says, not in an issue.

---

## Project Overview

Fijerena is a native Android media player for Xtream IPTV, Jellyfin, SMB shares, Remote M3U and phone Local files sources, written in Kotlin with Jetpack Compose. There is one app for TV, used with a D-pad, and one app for phones, used by touch. The phone app is portrait-locked, except in the player and in the Live TV dock while a channel plays.

- The apps run on NVIDIA Shield, Chromecast with Google TV, Sony Bravia, and Android phones and tablets. `minSdk` is 28, `targetSdk` 35 and `compileSdk` 37. A call to an API newer than 28 needs a version check (lint `NewApi`).
- A new image or font adds its source and licence line to `README.md` → "Artwork and Fonts".
- The apps are GPL-3.0-or-later (`LICENSE`), and the sync server is AGPL-3.0-or-later (`code/server/LICENSE`). A new dependency must be free software compatible with GPLv3. Do not add a proprietary SDK: F-Droid rejects them.
- Every contributor commit has a `Signed-off-by: Name <email>` line (`git commit -s`). This sign-off certifies the [Developer Certificate of Origin 1.1](docs/developer/DCO). A contribution has the licence of the part it changes.

Commit messages use [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/):

```
<type>(<scope>): <description>

<body: why the change is necessary, and what it changes>

Signed-off-by: Name <email>
```

- The type is one of `feat` (a new feature, or a change that users see), `fix`, `perf` (faster, or less memory or battery), `refactor` (no change in behaviour), `test`, `docs`, `build` (Gradle, dependencies, signing), `ci` (workflows, `scripts/check-*.sh`), `chore` (other work, such as a release) and `revert`. The first line of a revert is `revert: <its description>`, and the body gives the reverted commit's hash.
- The scope is optional. It is a module (`tv`, `mobile`, `player`, `network`, `ui`, `navigation`, `server`) or a feature area (`epg`, `sync`, `sports`, `settings`, `search`, `i18n`). Leave it out for a change across many areas.
- The description starts with a lowercase verb in the imperative ("add", not "added") and has no full stop. The first line is 72 characters or fewer.
- A breaking change has `!` after the type or scope, and a `BREAKING CHANGE:` footer that says what breaks. For example, a backup file or a sync message that older apps cannot read.
- A release commit is `chore(release): <version>`, for example `chore(release): 2026.12.13.01`.

`scripts/check-commit-messages.sh` checks the first line of every pushed commit in Static checks. Run it before you push.

---

## Tech Stack

The versions are in `code/gradle/libs.versions.toml` (the Jellyfin FFmpeg decoder is in `code/core/player/build.gradle.kts`), and [DEVELOPING.md](docs/developer/DEVELOPING.md) → "Tech Stack" lists them. The rules ([why](docs/developer/DEVELOPING.md#libraries-and-pins)):

- Sources compile to Java 21.
- Robolectric Compose tests use the v2 `createComposeRule` (`androidx.compose.ui.test.junit4.v2`).
- Material 3 stays pinned `strictly`.
- A selectable TV surface is `Surface(selected, onClick)` with `SelectableSurfaceDefaults`.
- Every database runs on the bundled requery SQLite, never the system SQLite: open it through `BundledSqlite.factory()` and `BundledSqlite.createFile`.
- The Jellyfin FFmpeg decoder stays on the player's Media3 release.

---

## Module Architecture

The module tree is in [DEVELOPING.md](docs/developer/DEVELOPING.md) → "Project Structure".

### Critical Architectural Constraints

1. **No circular dependencies:** `core:player` must not depend on `core:network`. The player reads network settings from `SharedPreferences`.
2. **Unified domain:** map all provider data to the domain models in `core:player/domain/` before it reaches the UI.
3. **String IDs:** every media, category and navigation ID is a `String`, never an `Int`.
4. **Dependency injection:** get repository singletons (`MediaRepository`, `ProviderRepository`) from `AppContainer` (`core:ui`). Never create a repository in a ViewModel.
5. **Async initialisation:** a ViewModel initialises its repository dependencies asynchronously, never on the UI thread during composition.
6. **Long-lived scopes:** a scope that outlives a screen (singleton, service, repository) comes from `AppScopes.create(name, dispatcher)` (`core:player/diagnostics`), never a bare `CoroutineScope(...)` ([why](docs/developer/DEVELOPING.md#scopes-and-cancellation)).
7. **Do not swallow cancellation:** in suspend code, put `catch (e: CancellationException) { throw e }` before a `catch (e: Exception)`, and use `suspendRunCatching` (`core:network`), not `runCatching`, around a suspend call. `scripts/check-cancellation.sh` enforces it. Mark a deliberate or non-suspend case `// cancellation-ok: <reason>` on the catch line or the next line. Its file allow-list only shrinks.
8. **Service from Compose:** in a composition-scoped coroutine use `StreamingPlaybackService.awaitInstanceOrNull()`, never `awaitInstance()`. The `ServiceDestroyedException` of `awaitInstance()` crashes the app.
9. **`xtream_v2.db` holds user data:** every version bump needs a real `Migration`. The destructive fallback covers only files older than v7. See [Schema Changes](#schema-changes).
10. **Secrets never fall back to plaintext:** an encrypted store that does not open is reset (`CredentialStoreHealth.markLost`). If it still cannot be created, use `CredentialStoreHealth.InMemoryPrefs`, never `getSharedPreferences`.
11. **Startup work that can crash sits behind `SafeMode.isActive`:** put it inside `FijerenaApplication.startBackgroundWork()` or the nav hosts' `initializeStartup()`, not around them. They do not run in crash-loop safe mode. They also do not run while `ProvidersDbGuard.isBlocked` is set, which means that `providers.db` comes from a newer build.
12. **No destructive self-healing:** code that runs by itself (startup, workers, sync) never deletes user data (`watch_state`, `favorite_state`, `sync_*`, providers, profiles, credentials) by inference. Only an explicit user action or a received tombstone may.
13. **ViewModel coroutines use `launchGuarded`** (`core:ui/utils/LaunchGuarded.kt`), never a bare `viewModelScope.launch`. Its `onError` sets the screen's error state. An init that builds a repository shows its failure and can retry. It does not crash, and it leaves no deferred waiting. `scripts/check-viewmodel-launch.sh` enforces it. Mark a deliberate bare launch `// launch-ok: <reason>`. Its per-file allow-list only shrinks. Validate values from live sync (`AppSettings.applyRemoteSetting`) before you store them.
14. **An `init` block comes after the properties:** declare every property with a value or a delegate above the class's first `init` block. An `init` that only calls `require` or `check` may come first. `scripts/check-init-order.py` enforces it ([why](docs/developer/DEVELOPING.md#init-order)).
15. **State after a suspend call:** change screen state with `_state.update { }`, and only the item the call was for. Never write back a copy read before the call. A load that a newer one replaces runs in one cancellable job and copies its ids into locals when it starts.

---

## UI & Coding Standards

In this section, "the gate" is `scripts/check-design-system.sh` (CI). Rules for one app name it. The others apply to both apps.

### 1. STRICT: No Hardcoded UI Values

Every colour, dimension, spacing and animation duration comes from a design token, never a literal such as `16.dp` or `Color.White`.

- The core/ui tokens are `CinemaAlpha`, `CinemaAnimation`, `CinemaCornerRadius`, `CinemaSpacing` and `LocalUiStyle` (`UiStyle.kt`). The TV tokens are `TvDimensions` and `TvFocusTokens`, and the mobile token is `MobileDimensions`. The re-export files are TV `CinemaColors.kt` and `Spacing.kt`, and mobile `Color.kt` and `Spacing.kt`.
- On the phone, spacing follows the Look. `CinemaSpacing` and mobile `Spacing` steps are composable getters scaled by `UiStyle.spacing` (`LocalSpacingScale`). Outside composition (for example a shape, a draw or layout lambda, a top-level value or a style object), use `CinemaSpacing.Base`, or read the step into a value in the composable first. TV `Spacing` keeps the base steps.
- Read colours from the `CinemaTheme.colors` roles. Never read `MaterialTheme.colorScheme` or the `Cinema*` values of `CinemaColors.kt`. Only theme files read those values, and the gate counts a direct read.
- The design system is STRICT. Every look comes from the colour theme (`CinemaThemePalette`) and the Look and Feel (`UiStyle`), through `CinemaTheme` (colour, text, shape and border roles). Then it goes through one style class per kind of element (`ButtonStyle` with `TvButtonStyle` / `PhoneButtonStyle`, …), then through components. Feature code uses components and roles only. It has no colour, `.dp` / `.sp`, `FontWeight`, corner shape, raw Material control, alpha number or type value. For an alpha, use `CinemaAlpha`. For a type value (`fontSize =`, `fontSize *`, `FontFamily.`), use a `TextRole`, `CinemaCodeText` for machine text, or `ProfileAvatar(initialRole = …)`. A new kind of element gets a style class and a component first. The gate holds every file to its allow-list count, which only goes down.
- Buttons use the components with a `ButtonKind` (Main, Other, Danger). On TV these are `CinemaPrimaryButton` / `CinemaSecondaryButton` / `CinemaDangerButton` / `CinemaButton(kind)`, `CinemaButtonArea`, `CinemaIconButton` and `TvIconAction`. On the phone they are `CinemaDialogActionButton(kind)` and the `CinemaButton` family. Never give a button colours, shapes or borders, and never use a raw Material button: change the look in the style. On TV every kind rests in the same quiet fill, and a danger label is in the danger colour, so focus is the only strong colour. The phone keeps each kind's fill.
- Every phone screen uses `MobileScreenHeader` (`HeaderGround` over artwork) as its top bar, never `TopAppBar` or `TopAppBarDefaults`. `UiStyle.topBar` sets its look. A page gives `title` and `subtitle` as text. A category or a count goes in the subtitle. The content form is for a tab root only (`MobileSourceTopBar`). The gate checks both.
- Panels, rows and focus fills come from components. Never use a raw `Surface(` or `ListItem(`, and never make a fill or outline with `.background(` / `.border(`. A plain panel is `CinemaPanel` or `Modifier.panel(PanelFill, PanelCorner)` (`panelOutline(PanelOutline)`), with a `PanelFill` that names its purpose (`Ground`, `Notice`, `DialogScrim`, …). On TV, use `TvPanel` for a full-screen panel, `TvCard` with a `TvCardLooks` look for a focusable row or card, and a `FocusModifiers.kt` modifier for a focus fill or outline. On the phone, use `SettingsListRow` for a preference, `CinemaChoiceRow` for a menu row or a row over video, a toggle row for a choice, `CinemaRow` for any other tappable row (`CinemaRowDefaults.inPanel()` in a padded panel), and `CinemaCard(onClick[, onLongClick])` for a card. Never use `.clickable`, `.combinedClickable`, `.toggleable` or `.selectable` outside `ui/components`. Mark a tap target that is not a row `// look-ok: <reason>`. A new panel or focus look gets a `PanelFill`, `TvCardLooks` look or focus modifier first. The gate counts these calls.
- Film and show lists stay rows, never a poster grid. Poster cards are only for the phone's Home rows, an actor's rows and More Like This.
- A row with a check box, radio or switch is a toggle row that takes the tap on the whole row. On TV it is one focus stop, and OK toggles it. The phone uses `CinemaCheckRow` / `CinemaRadioRow` / `CinemaSwitchRow`, and TV uses `TvCheckRow` / `TvRadioRow` / `TvSwitchRow`. Label, supporting text, icon and `enabled` are data, and `labelIsName` marks a source's or a Look's name. Several choices are check rows. One choice is radio rows: every picker, the source chooser, the search filter's source, and the player's track and quality lists. The mark follows what is active, never focus. `CinemaChoiceRow` is for action menus and lists over video (`overMedia`), never a picker. It takes its parts as data, never content. A page gives a row its inset through `modifier`, and the row sets no side padding. A card's own switch may stay, marked `// look-ok: card control: <what it does>`. The gate fails `CinemaCheckbox(` / `CinemaRadioButton(` / `CinemaSwitch(` outside the components, the retired `TvOptionRow(`, and a `CinemaChoiceRow(` with a content lambda.
- Several page buttons on the phone are a `CinemaButtonStack` (full width, one Main). An occasional action (refresh, retry) is an `IconAction` in the header. Never use a grid of buttons of different widths.
- Each Settings row has a `SettingsRowKind` that says what it does: phone `SettingsListRow(kind = …)`, TV `SettingsRow(kind = …)`. A `Navigation` row opens a page, picker or dialog and shows the chevron (›). An `Action` row runs, confirms, or only shows a value, and has no chevron. The gate fails an empty `trailing = {}`. Heavy maintenance (Shrink Database, Clear all guide data) asks first.
- A new Settings row gets a search entry in `settingsSearchEntries` (core/ui `settings/SettingsSearchEntries.kt`). The entry gives the title, description, page, TV picker, who sees it (Admin page, `nerdOnly`, `SettingsCondition`) and apps. A row that is not a setting goes in `NOT_SETTINGS`. `SettingsSearchEntriesDriftTest` enforces it. Build the row with `SettingsRow` / `TvSwitchRow` (TV) or `SettingsListRow` / `CinemaSwitchRow` (phone), which register it in `SettingsRowTargets`. Else put `Modifier.settingsRowTarget(title)` on its focusable element.
- On Settings lists, the row action icons go Refresh, Edit, Auto-refresh (`CinemaIcons.Schedule`), Delete, in that order.
- A phone page's scrolling list ends with `LocalDockInset.current` of space, so that it ends clear of the bottom bar. The gate fails a file with `MobileScreenHeader(` and a lazy list or `verticalScroll(` that does not read `LocalDockInset`. Mark a scroll that is not under the bar `// dock-ok: <reason>`.
- A heading over a group in a list is `SectionHeader(title, count, trailing)`. A header that folds its group sits in its own `CinemaRow` (phone) or `TvCard` (TV). The name of a small group in a panel, dialog or filter is `GroupHeading`. Never pick a text role for these in a screen.
- The other phone controls are `CinemaPullToRefresh`, `CinemaTooltip`, `CinemaSlider` (the scrubber) and `CinemaSearchField` (every search screen and tab). The gate counts a raw `Icon(`, `Slider(`, `PullToRefreshBox(` or `TooltipBox(` outside `ui/components`.
- Dialogs take their actions as data. Use the app's `CinemaAlertDialog` from `ui/components`, not the core one, with `main`, `others`, `danger` and `cancel` as `DialogAction(label) { … }`. The Look lays them out (`UiDialogTokens.actions`). The gate fails `confirmButton =` / `dismissButton =`. TV focus opens on the main action, or on Cancel when there is a Danger action. A dialog of options passes `initialFocus` on its first item and keeps only its bottom buttons as actions. A form opens on its first field, never on Cancel or a disabled Save. The field component claims `DialogFirstField` for this. A TV form field is `ReadOnlyFieldWithEdit`. A `TvIconAction` goes in the content, not in the actions.
- A dialog's `title` is a string. Use `header` only for a title that needs more than text, such as the PIN pad's. Never pass `containerColor`, `titleContentColor` or `textContentColor`. Body parts are `CinemaSpacing.dialogBody` apart. The body has no button, except a form's inline control marked `// look-ok: form control: <what it does>`. A centred dialog keeps a safe margin above and below, and a tall body scrolls. The cancel action is **Close** where there is nothing to cancel and **Cancel** where it drops a choice or an action.
- Every menu of actions is phone `CinemaActionMenu` or TV `TvActionMenu`, with a title and `MenuAction(icon, label, removal, onClick)` items. This applies to the long press, the Menu key, More or ⋮, and "Browse <source>". Removals are in the danger colour, last, above Cancel. Cancel is the dialog's button, never a row. Every action closes the menu. TV focus opens on the first safe action, or on Cancel when all are removals. One choice from a list is a picker dialog, never a drop-down. The gate fails `DropdownMenu` / `ExposedDropdownMenu`, a button in a dialog body, a colour given to a dialog and a Cancel row.
- A phone sheet is `CinemaSheet`, and the Look sets its form (`UiDialogTokens.sheet`). The sheet owns its content padding. A sheet of rows that pad themselves gives `rows = true` and a `CinemaSheetHeader`. A dialog, even a big form, is `CinemaAlertDialog`, with `wide = true` on TV for a big panel. A TV picker over the player is `TvOverlayPanel`, in the screen's tree. Never call `ModalBottomSheet`, `Dialog(`, `BasicAlertDialog` or `DialogProperties(` in a screen. The gate counts them.

### 2. D-Pad & Focus (TV)

Every interactive composable is D-pad navigable, and every TV screen follows this focus contract. The behaviour of each screen is in [NAVIGATION_GUIDE.md](docs/developer/NAVIGATION_GUIDE.md) → "TV Focus".

1. **One focus stop per row.** OK does the row's one job. A row that needs several visible actions (Settings' Sources, guide sources) uses labelled trailing buttons in fixed-width slots.
2. **No 2-D grids in Settings.** Options are vertical lists.
3. **Up/Down never skip content:** a block that shows information is focusable or inside a focusable row.
4. **Left goes back one level** (pane → rail, picker → row). Right only reaches a row's trailing slots. Exception: a tab row (the Live TV channel panel, browse's tabs) uses Left/Right for its tabs. Back leaves the panel, and Left on browse's first tab goes to the categories.
5. **Entry focus is the useful item:** the current value in a picker, the first row on Sources, the first action (never Cancel) in a menu.
6. **Back restores the exact control** that opened the screen, at the same scroll position.
7. **Destructive actions are never the first or default focus, and always confirm.** Exception: the removal of one row is immediate, with Undo (Row actions). Clearing a whole list (Clear Recent, recent searches) asks once with Cancel focused (`ClearSearchHistoryDialog`), then focus goes to the search field.
8. **The focused control never disappears under focus:** a control that hides on a scroll or state change stays while focused, or hands focus on first. A "Focus lost, given back" entry in Logs (`MainActivity.dispatchKeyEvent`) is a bug to fix on that screen.

The primitives (`code/tv/.../ui/components/input/`) and the other TV rules:

- Land focus with `requestFocusWithRetry` (`FocusRetry.kt`) from a `LaunchedEffect`, never with `requestFocus()` in a `try`/`catch` or `runCatching`. Act on its Boolean result, and pass a `fallback` when there is an obvious second target. `scripts/check-focus-retry.sh` enforces it ([why](docs/developer/DEVELOPING.md#focus-retry)).
- Back returns focus through `NavReturnFocus.kt`. A control that navigates calls `returnFocus.leaveFrom(key, listState)` first and has `Modifier.navReturnFocusTarget(returnFocus, key)`. Each screen has one `NavReturnFocusEffect` (`rememberNavReturnFocus()`). A first-open focus effect skips while `returnFocus.key != null` or `isReturn` is set.
- Two-column screens use `tvPane` (`TvPane.kt`). Use one `rememberPaneFocus()` per column, `pane.bind(...)` in the list, `Modifier.tvPane(pane, exitLeft/exitRight = neighbour)` on the column, and `Modifier.paneItem(pane, key)` on each row. Never leave a column switch to Compose's geometric search, and never add `focusRestorer` to a pane. See NAVIGATION_GUIDE.md → "Panes (`tvPane`)".
- A content row (channel, title, category, Live TV panel row, TV Guide cell, Home card) is one focus stop. Long-press OK or the Menu key opens its action menu, and a non-focusable "⋮" on the focused row is the hint. A removal is immediate: focus goes to the row that took its place (`rowAfterChange` / `cardAfterChange`). `TvUndoBar` offers Undo under the list, by the Menu key or a held OK (`undoOnRemoteKeys`). Content rows have no hidden trailing ★ / ✓ / 🗑 buttons. See NAVIGATION_GUIDE.md → "Row Actions".
- Every text field names its keyboard with `FieldKeyboards` (core/ui: `Url`, `Username`, `Password`, `Name`, `Code`, `SignedNumber`, `Verbatim`). The default keyboard autocorrects.
- A kept error is a code, not text. An error stored in a database or a preference (`last_error`, `lastSyncError`) is `StoredError(...).encode()` (core:network). Show it with `storedErrorText` (core:ui) or `StoredError.message`, so that it is in the current app language. An old text value shows the generic message.
- Stats and extra information are for a Nerd, not for the Admin. Source badges, TMDB ids, stats lines, the TV codec line, wait details and raw error text show only for a Nerd. The Details tab's TMDB page link is for every profile, and only its "None" row is a Nerd's. In a composable, read `LocalNerd.current`. Elsewhere, read `AppSettings.isNerdMode`, as in `friendlyErrorMessage(e, context, appSettings.isNerdMode)`. `isAdmin` gates management only, and Home's "Updated …" time. The player's Stats button is for everyone.
- Raw error text on screen is masked with `Redact.text`, because it can hold a URL with the login and password. `friendlyErrorMessage` and `ProviderRepository.updateSyncStats` do it.
- A badge on a card uses `BadgeKind.OnCard`, and a badge on the screen's surface uses `Neutral`. A theme can set one fill for both (`CinemaThemePalette.badgeFill`). Badge text is `TextTone.OnBadge`.
- A TV text field reached by D-pad is a `TvSearchField`. At rest it is a focus stop. OK opens the keyboard, and Back closes it (`onInterceptKeyBeforeSoftKeyboard`). At rest it looks like the open `CinemaTextField`: corner and outline, no fill, and a white focus outline. Its `leadingIcon` says what it does (Search, or Add). A form field is `ReadOnlyFieldWithEdit`. Never use a raw Material field, not even by its full name. The gate checks `androidx.compose.material3.OutlinedTextField(` and the others.
- There is one "current" style: `Modifier.currentIndicator(active, …)` (`TvInputDefaults.kt`). It puts an accent bar (`TvFocusTokens.currentAccent`) on the leading edge, or on the bottom edge for tabs (`CurrentIndicatorEdge.Bottom`), and uses `TvFocusTokens.currentText` for the title. A selected row has no tint or outline. A focused current row keeps the bar.
- Mark as watched is `CinemaIcons.MarkWatched`, and Mark as unwatched is `CinemaIcons.MarkUnwatched`. The gate checks `MenuAction`. A detail page's toggle keeps its state icon. An episode row marks through its action menu, never through a toggle on the row. Use each surface's existing menu or toggle, and add no new way to mark. Hide every watched mark where `MediaRepository.supportsMarkWatched` is false (Jellyfin).
- For tabs and chips, the components set the text role and marker. Page tabs (`TvSectionTabs`, season tabs, `TvSelectableButton(tab = true)`) have the bar on the bottom edge, no fill at rest, and the white focus fill only while focused. Tabs with icons show the label only on the current and focused tab. Phone season tabs have an accent bar and no fill. Phone detail tabs scroll. A filter chip has the bar on the leading edge. A name that opens a page (Director) is the same chip, never selected. Chip labels take the Look's style through `ProvideChipLabel`.
- A day heading over games or airings is `TvDayHeading` / `MobileDayHeading`, with a band behind it only while pinned.
- Source badges are for a Nerd only, and `SourceBadge` draws nothing for other profiles. They end the title line on every list row, category row and Home card. They are also in every picker or dialog row that names a source (`sourceFilterLabel` for the search filter). A picker row takes the source as data (`sourceName`), never "name · source" or "source (n)" in its label.
- On a detail page, the hero actions go in this order: Play or Resume (`ButtonKind.Main`), Start over, Favourite, Watched (Mark show watched), Wishlist, Trailer, More (TV). All of them except Play are icon actions. The phone puts Send to TV after Trailer while a TV can take it. The show page's compact header keeps Play as `Main`.
- Truncated text ends with "…". A text with `maxLines` sets `overflow = TextOverflow.Ellipsis`, also under `bounceMarquee` (`scripts/check-text-overflow.py`). A marquee is for TV focus only: the gate fails `bounceMarquee` / `basicMarquee` under `code/mobile/`. Where a card has room, the title takes two lines (`minLines = 2`). A short name on a narrow tile is `CinemaWordLines`.
- The focus look comes from `TvFocusTokens`, `LocalUiStyle.current.grid` and `FocusModifiers.kt`. A focused button, tab or chip turns solid white with dark content, so its content inherits the surface colour. It has no fixed `tint`, and a `CinemaText` in a button keeps `TextTone.Inherit` (`scripts/check-button-text-tone.py`). A focused card lifts with `cardFocusGlow`, or with `cardFocusBorder` in a Look that does not scale. Rows, inputs, tiles, the rail and avatars keep the white outline. Avoid complex animations on mid-range TV chipsets.
- Action buttons are icons: TV `TvIconAction` / `CinemaIconButton`, phone `IconAction` / `CinemaIconButton`, and `DetailIconAction` on detail pages. Never use a raw `IconButton`. The label shows only while focused on TV and in a long-press tooltip on the phone, and is the content description. Play and Resume show the play icon (`PlayButtonLabel`, `CinemaPrimaryButton(icon = CinemaIcons.PlayArrow)`), never "▶" in a string. An icon's colour is a `TextTone` (`tone =`, `iconTone =`), never `tint =`. A delete icon is `TextTone.Danger`. **Add** is an Add icon action in the page header, else at the end of the list. Text stays for dialog buttons, a screen's single main action, form submits and setting value rows. Never change icons into text buttons without a maintainer's decision. The gate checks raw `IconButton(`, `Icon(`, `tint =` and "▶".
- Lists are plain `LazyColumn`/`LazyRow`, never `TvLazyColumn`/`TvLazyRow` ([why](docs/developer/DEVELOPING.md#libraries-and-pins)).
- On TV, where a focused `Button`/`Surface` exists, intercept Back in `onPreviewKeyEvent` on the root, because `BackHandler` misses the first press. See NAVIGATION_GUIDE.md → "TV Back on Detail Screens".
- In-tree overlays trap focus. A picker in the screen's own layout, not in a `Dialog` window, wraps its content in `.focusProperties { onExit = { cancelFocusChange() } }.focusGroup()`, in that order, and focuses its opener on close. `FocusRequester.Cancel` does nothing here. Do not trap an overlay that animates out while focused. A TV banner takes the keys without moving focus, and is not drawn while a `Dialog` window has the window focus. A new banner uses `TvBannerKeys` and `TvBannerPanel` (`TvBanner.kt`), never a copy.
- A pane that waits shows `TvLoadingState` / `MobileLoadingState`. `MitadyLoading` is only for an inline line in `TextRole.Body`, and the gate checks it.
- A real failure shows `TvErrorState` / `MobileErrorState`, with Retry and an auto-retry when online. Every "nothing here" is `TvEmptyState` / `MobileEmptyState`, with an action only when it helps. Never show a `CinemaText` of a `*_no_results*` / `*_empty*` string: the gate checks it. A search with no results uses `search_no_results_query_format` or its kin. A TV empty state that changes as the user types gives `takeFocus = false`.
- Do not use a `Toast` or a screen's own `SnackbarHost`. A short message goes through `AppNotices.show(text)` (`core:ui`). Undo after a removal is the phone's `LocalCinemaSnackbar.current.show(name) { … }` or the TV's `TvUndoBar` in the screen's column under the list, with no alignment or padding. The list takes `Modifier.weight(1f)`. A removal from Favourites, Recent or the Wishlist has Undo everywhere. Exception: a message while the app can be behind another app stays a `Toast`, marked `// look-ok:`. The gate checks this.
- A TV screen header is `TvScreenHeader`. List rows take their look from `TvListRowDefaults`, and settings and input rows from `TvInputDefaults`. Channel logos go through `CinemaThumbnail` with `ThumbnailContentType.LIVE_TV`. Provider separator rows (`#### … ####`) are non-focusable headings. They are never played, zapped to or counted. Never scale sizes per screen: Text & grid size scales the app through `LocalDensity` at the root.
- A change to a screen's focus order updates its Robolectric focus test (`code/tv/src/test`, `FocusWalk`) in the same commit. Where no test covers that move, it updates its walk in `scripts/focus-walks/` ([RUN_GUIDE.md](docs/developer/RUN_GUIDE.md) → "Focus Walks").

### 3. Safe Margins (TV Overscan)

Every TV root container uses `Spacing.tvSafeMarginHorizontal` and `Spacing.tvSafeMarginVertical` (56 dp / 32 dp).

### 4. Typography

- TV body text is at least 18 sp.
- A bundled font (`UiFonts`, set by `UiTypeTokens.fontFamily` / `titleFontFamily`) has its licence in `licenses/fonts/`.
- TV images decode at 1080p at most (`MaxImageSizeInterceptor` in `FijerenaApplication.newImageLoader`).
- The TV UI scale (`AppSettings.uiScaleChoice`, `autoUiScale`) applies only through `LocalDensity` in TV `MainActivity.kt`.

### 5. Strings and Titles

- Every user-visible string is a resource in a `core` module (`core/ui`, `core/network`, `core/player`). Add it to `values/`, `values-fr/` and `values-mg/` in the same change, with the same keys in all three. `tv` and `mobile` hold only `app_name`. A count with a noun is a `<plurals>` resource (`pluralStringResource`, `getQuantityString`, `UiText.PluralResource`), never "%1$d categories" or "item(s)". The gate checks it. Join separators between parts of a line in code, with a space on each side, because a resource drops a leading space.
- In the UI, content providers are "sources" (French *source*, feminine, and Malagasy *loharano*). EPG/XMLTV feeds are "guide sources" (*source de guide*, *loharanon'ny fitarihana*). Code and string keys keep "provider" (`providerId`, `provider_add_title`). "Provider" stays in the UI only for the company that sells the IPTV service.
- English has one word for each thing: "film" and "show", not "movie" and "series". One action has one name on every screen.
- Title Case is for English only. It applies to screen and dialog titles, headings and Settings row labels ("Add a Channel to Recent After"). Small words (a, an, the, and, or, but, of, to, in, on, at, by, for, with) stay lower case unless first or last. Brand names stay as they are (TMDB, PIN). Buttons, menu items, chips, descriptions, messages, hints and values use sentence case, and French and Malagasy use sentence case everywhere.
- Show raw provider titles with tags (`EN - …`, `4K-NF - …`) through `BadgedTitle` (`core:ui`) or `parseDisplayTitle` (`TitleLanguage.kt`), so that the tag becomes a `LanguageBadge`. A category named by one tag shows as that badge (`categoryNameAsTag`). A row with no title left shows its raw name, else its category (`rowDisplayTitle`). Episode names go through `episodeOwnTitle` / `playerEpisodeName` / `episodeTitleWithoutSeries`. Stats for Nerds shows the raw names.

### 6. Coding Style

- A function has one return statement.
- A parser change adds or updates a fixture. A change to code that reads provider data (Xtream, XMLTV, M3U, Jellyfin, TMDB, sports, sync) comes with a fixture and a test that reads it. The fixture goes in `src/test/resources/fixtures/<kind>/`, in `core/player` for Xtream and in `core/network` for the others. Load it with `fixture("<kind>/<file>")`. A `rec-<action>` file is a recorded answer cleaned by `scripts/record-provider-fixtures.py` ([RUN_GUIDE.md](docs/developer/RUN_GUIDE.md) → Recording Provider Fixtures). A hand-written `var-<action>-<quirk>` file has a test that names the quirk's source. A new file is at most 16 KB, with 3 to 5 items per list. Tests parse with `XtreamJson` and `TmdbJson`, never a copy. A sync protocol change updates `fixtures/sync/`, which the server's tests also read. A fixture has no login, provider host, address, token or private title (`scripts/check-fixture-privacy.sh`).
- `./gradlew ktlintCheck` checks the style with the rules in `.editorconfig`, and `./gradlew ktlintFormat` fixes it. Run them in `code/`, the Gradle root. Keep ktlint-gradle at 14.1 or later. The development environment is Ubuntu Linux.

---

## Player Implementation

The player's behaviour (keys, gestures, resume points, Up next) is in [FEATURES.md](docs/user/FEATURES.md) → "Player". Keep the code to it. Rules:

- Create each media source with `StreamingMediaSourceFactory.createMediaSource()`.
- `AdaptiveLoadControl` picks a buffer profile (Live TV or VOD, Wi-Fi or cellular) from `NetworkBufferProfile`. VOD keeps no back buffer, and its byte cap scales with the heap (`vodTargetBufferBytes`) ([why](docs/developer/DEVELOPING.md#player)).
- `PlaybackViewModel` delegates the playback state to `StreamingPlaybackService`, a `MediaSessionService`.
- OK shows the controls only and never pauses or resumes. On TV it opens `TvPlayerControlsOverlay`. Double OK closes the stats overlay. Only the pause button or `KEYCODE_MEDIA_PLAY_PAUSE` pauses.
- A relative VOD seek uses `PlaybackViewModel.seekRelative(offsetMs)` and counts from `seekTarget` while the player has not reached it. TV Left/Right and REW/FF move one scrub cursor (`stepScrubCursor`). `commitScrub` runs on key up or OK, and Back cancels. The phone's double tap seeks (`SeekTaps.kt`) and never pauses. Swipes are in `ChannelSwipe.kt`.
- Live TV is one nav entry. On TV, `Screen.LiveTvTab` hosts browse. The preview (`LiveTvSplitLayout`) and its full screen are layers over it while `livePreviewChannelId` is set, never nav entries. An entry that opens on one channel (Search, EPG Browser, TV Guide) pushes its own `CategoryList` with `showPreviewPane = true`. The phone's dock and full screen are local state (`dockTarget`, `fullScreen`). Both apps go full screen on the same engine connection, and Back always stops once before it leaves Live TV. `LiveTvChannelPanel` lists the zap order (`ChannelContext`). See NAVIGATION_GUIDE.md → "Live TV Preview / Dock Back-Stack".
- There is no Previous episode button.
- The stats overlay is not focusable on TV, so the remote keeps control of playback. The stream info line shows on TV only for a Nerd (`PlayerScreenState.isNerd`).
- Resume and Up next come from `WatchProgress.kt` and `UpNext.kt` (`UP_NEXT_MAX_UNANSWERED`, `upNextOnEnd`), the one rule for every screen.
- Every position save goes through `StreamingPlaybackService.positionSaves`, a process-wide `SharedFlow<PositionSave>`. The player screen collects it in a composition-scoped `LaunchedEffect` (`loaderViewModel.recordHistory`). Never attach a callback to a service instance. Keep each teardown stage of `releasePlayerAndSession` in its own `releaseStage`, with the singleton reset last ([why](docs/developer/DEVELOPING.md#player)).
- A new request/response call gets its client's overall deadline: 60 s for Xtream metadata, Jellyfin and sync, and 30 s for TMDB. A bulk download opts out (`requestTimeoutMillis = INFINITE_TIMEOUT_MS`). Streaming clients, EPG downloads and the sync WebSocket get no call timeout.
- An Xtream playback URL goes through `XtreamLoginPicker.forPlayback`, which `XtreamMediaProvider.resolvePlayableStream` calls. A refusal can move it to another login (`AlternateLogin`). Compare stream URLs with `XtreamStreamUrl.sameStream`, never `==`.
- An Xtream catch-up programme plays through `Screen.Player` with the archive window (`catchupStartSec` …) and `isLive = false`, so every `isLive` branch takes the VOD side. The loader skips Recent and positions for it. `CatchupAvailability.isPlayable` is the one rule for what replays. The timeshift start uses the panel's clock (`XtreamPanelClock`).
- A screen can leave for a screen that plays at once, such as catch-up's Back and Watch live, or Start over. That screen stops the one player with `StreamingPlaybackService.getInstance()?.stop()`, not with `PlaybackViewModel.stop()` or `stopAndRelease()`. Then it does not pause, stop or release the player on its way out. `PlaybackViewModel.onCleared` stops the player only while it plays that view model's stream. A TV screen that plays registers `PlayHandoverEffect`, which Send to TV calls before the next player opens ([why](docs/developer/DEVELOPING.md#player)).
- A log of a URL or exception text that can hold credentials goes through `Redact.text` (`core:player/diagnostics`). `CrashLog.record` does it already.
- Passwords stay in the credential store. The automatic Xtream guide source is stored as `<server>/xmltv.php` and gets its login only for the request (`AutoXmltvSources.fetchUrl`). Never write a URL with credentials to `epg_source` or an export. Android backup and device transfer stay off (`data_extraction_rules.xml`). Keep `PRIVACY.md` true when what the app stores or sends changes.
- A query or filter that hides excluded categories keeps an item with `allowed = 1`. This is a Parental Controls exception, as the `XtreamStreamDao` KDoc says.
- A change to a provider's settings, URL or login goes through `MediaProviderFactory.providerChanged(id)` (app) or `SyncEngine.Listener.onProvidersChanged` (sync). These drop the cached repository and provider together. Never call `MediaProviderFactory.clearCache` alone for it.
- Live TV goes into Recent after `watchDelaySeconds` of playback with a picture, counted from the engine's first picture (`StreamingPlaybackService.engineStream`, `awaitPicture`). A channel that never plays never goes into Recent. VOD goes into history after 2 % watched. Call `loaderViewModel.stopPlayback()` when the user leaves the player or changes the stream, so that the final progress is saved.
- Position and completion live in the `watch_state` table of `xtream_v2.db`, read through `MediaRepository`. Never add a SharedPreferences blob writer back ([why](docs/developer/DEVELOPING.md#watch-state)). `AppSettings.recentRowSize` limits the Recent row only, never what is stored.
  - Completion is sticky: upserts keep `MAX(existing, new)` of `isCompleted`. Only `setWatched(false)` or `setEpisodesWatched(…, false)` clears it.
  - A manual mark (`MediaRepository.setWatched`) leaves `lastPlayedAt` null, so Recent does not change. For Jellyfin it does nothing. A season or show is `setEpisodesWatched(seriesId, season, watched)`, where a null `season` means the whole show. It writes one row per episode that exists now, in one transaction.
  - For TMDB dedup, films join `xtream_streams` on `tmdbId`. Episodes join `xtream_series` on the series-level `tmdbId`, then `(season, episodeNum)`. Never use the episode-level `tmdbId`, because providers leave it empty.
  - `audioTrackIndex` / `subtitleTrackIndex` persist per row, with a series-level fallback for a new episode.

---

## EPG & Indexing System

The pipeline, the index and the search are in [EPG_GUIDE.md](docs/developer/EPG_GUIDE.md). Rules:

- User refreshes and the on-connect `refreshOutdatedSources` go through `RefreshQueue`. `EpgSyncWorker` calls `processAllSources` → `processAllSourcesInternal` inline, under its wake lock ([why](docs/developer/DEVELOPING.md#epg)).
- A guide source is stale after its `refresh_interval_hours`, or after 24 h when that is off (`EpgRefreshSchedule.staleAfterMs`, `isDue`). `EpgSyncWorker` runs at the shortest enabled interval and refreshes each due guide source once. It does this for every source that Search the guide reads (`GuideScope`). An off source (-1) refreshes only while it was never ingested. See EPG_GUIDE.md → Refresh scheduling.
- With no index (`EpgIndexState.NotIndexed`), search returns null. With a stale FTS index (`isFtsStale()`), it uses the title `LIKE` scan (`EpgSearchPath.LIKE_FALLBACK`) and throws `EpgIndexBusyException` only if that fails. `rebuildFtsAndUpdateState()` clears the stale flag before it publishes `Indexed`. Keep the staging→primary swap and the FTS `'rebuild'` in one transaction (`EpgIndexer.swapAndRebuildFts()`).
- Keep the conditional request (`If-None-Match` / `If-Modified-Since`) and the SHA-256 check, after decompression for gzip. An unchanged source skips ingest, stays out of the id list of `swapAndRebuildFts` and keeps its counts (`EpgSourceDao.markUnchanged`). A hash match skips only within 24 h of the last real ingest. Ingest has no date filter.
- Check `totalRead` against `Content-Length` when the server sends it. A mismatch is a download error.
- To clear all guide data, use `destroy()` + `getInstance()`, never `DELETE FROM`, and cancel work with `RefreshQueue.cancelAll()`. `EpgManagementViewModel` gets the database through `db()` and bumps `_dbGeneration`, so that its flows move to the new instance ([why](docs/developer/DEVELOPING.md#epg)).
- A guide source serves its sources through `epg_source_provider`, and its channels match per linked source. Never merge a source's own Xtream guide (`<host> (Bulk)`) with another guide source: two logins on one server share the URL, but not the channels.

---

## App Navigation & Features

- At startup, `NewerData` / `SafeMode` come first when they apply. With a source, the TV opens home (`ContentTypeSelection`, through `ProfilePicker` when there are several profiles), and the phone opens its last tab. With no source, an admin gets Add Source over Settings, and other profiles get Home. See [NAVIGATION_GUIDE.md](docs/developer/NAVIGATION_GUIDE.md) → "Back-Stack Rules".
- The leftmost focusable items of every TV screen take `Modifier.leftToRail()`: Left opens the navigation rail, and Right returns to the same item. Exceptions: the TV Guide (only its channel column) and screens that call `HideTvNavRail()`. Sections are saved stacks (`Screen.LiveTvTab` / `MoviesTab` / `TvShowsTab` / `SportsTab`). Call `clearSectionStacks()` on every profile switch.
- Xtream search is local FTS4 (`xtream_streams_fts` / `xtream_series_fts`), with no network call.
- A source screen shows the last sync's catalogue change only for Xtream and while `lastSyncError` is null. Home's running sync count comes from `CatalogSyncProgress` through a `ProgressThrottle`, never from a count query. During a first sync (`ProviderSyncRunner.firstSyncs`), empty Home sections say "Still loading your library…".
- Settings shows Your Profile, the Admin sections and About. Without Admin, it shows Your Profile and About only. Admin turns on with 7 taps on the version in About while no profile is an admin. A setting of the whole household or device goes in Admin. A setting of one profile, theme and Look and Feel too, goes on the profile's page. Your Profile shows only personal rows. A profile's Admin rows show only in the Profiles section. A retired Look id reads as its replacement (`styleById`).
- Write "Admin" in UI text and "admin" in code (`AppSettings.isAdmin`, `ProfileActor.isAdmin`, `isAdminOnly`, `AdminGroup`). Never write "Expert" or "developer mode".
- A profile's optional PIN is asked only before what changes shared setup or another profile. It is asked once per session when the first Admin section opens (`SettingsGroup.adminOnly`, `AdminGroup`), and a new row needs no guard of its own. It is also asked on the screens that those sections open (`isPinGuarded`). It is never asked on opening Settings or Your Profile, on picking a profile or at launch. The exception is the child lock (`SwitchLock.ON`, off in code).
- The profile roles Child, Admin and Nerd are synced flags per profile. `ProfileRules` (core/ui) decides who changes what. Editors only hide what is not allowed. Never gate a management action on Nerd. A child is never a Nerd: `nerdMode` reads false for a child, and every path that makes a profile a child clears the flag. Only an admin adds a Nerd or changes another adult's Nerd flag. An adult changes its own flag with no PIN. There is no "last Nerd" guard, and Nerd is never copied from Admin.
- TMDB is opt-in. No release build has a key. A debug build seeds one from `TMDB_API_KEY` in `code/local.properties`. The user enters theirs (`TmdbKeyStore`, synced as `tmdb_api_key`). Every TMDB call goes through `TmdbApiService`, which throws before a request when there is no key. A 401 marks the key rejected. Check `hasApiKey()` before TMDB work. Keep a TMDB-only section (logo, related rows, age rating) absent, not empty, when it gets nothing.
- Sports sources are gated and followed-only. Every sports call goes through `SportsData` / `SportsApi` (`core:network/sports`). Admin's **Sports** switch (`AppSettings.showSports`) gates all of it. When it is off, there is no sports API call and no sports UI. A child profile gets no sports call or UI. Read only what the profile follows (`FollowedSports`). A page opened from search reads its games once. A game's channels come from `ReminderChannelFinder.liveChannels`. They show only the profile's channels, guide programmes and event channels that carry the game (`GameChannelMatcher`). A network's name only finds channels, and never shows as where the game is on. Do not use TV-rights or broadcaster data.
- `ProviderRepository.deleteProvider` deletes a source's rows from every catalogue table of `xtream_v2.db`, 1,000 per commit. It also deletes its SharedPreferences (`provider_creds_*`, `media_cache_*`, `xtream_cache_*`). A circuit breaker stops deletions when the valid provider list is empty. `sweepOrphanedCatalogData` runs in `EpgSyncWorker`, and at start only after an interrupted deletion (`orphan_sweep_pending`). It removes downloaded catalogue only and never throws.
- The app never runs `VACUUM` by itself. It runs only from Settings' Shrink Database, the only path that also removes orphaned credential files and EPG sources ([why](docs/developer/DEVELOPING.md#database-maintenance)).

---

## Multi-Provider Support

What each source type supports is in [FEATURES.md](docs/user/FEATURES.md) → "Sources" and in each provider's `ProviderCapabilities`.

- There is no device or current source. Each profile has its sources (`ProviderRepository.profileSources`). The sections, Search, Recent, Continue Watching, favourites and Search the guide merge its Xtream sources (`MergedLists`, `ProfileSections`). Other types get a **Browse <source>** entry.
- Every route, view model and `AppContainer.getMediaRepository(providerId)` call names a real source. Only a section's `CategoryList` uses 0, which means the merged list. A row carries its source (`MediaItem.providerId`) and opens, plays and acts there. A merged list fails only when no source loads.
- A setting edited per source picks the source first when there are several (`SourceChoice`). Guide Sources is one page for every source, with no chooser.
- Never read `providers.isActive`, which is unused.
- Add Source offers Local on phones only. It offers SMB on TV and phones (`addSourceTypes`). An existing source keeps its type when edited.

---

## Development Workflow

Commands, CI gates and workflows are in [DEVELOPING.md](docs/developer/DEVELOPING.md) → "Checks". Build, deploy and debugging are in [RUN_GUIDE.md](docs/developer/RUN_GUIDE.md). Run the `scripts/check-*` gates before you commit.

### Deployment Rules

- Use the deploy scripts, never `gradlew` + `adb install` by hand. They ask before they stop active playback. `scripts/app-package.sh <serial>` prints a device's app package.
- **Never install to real hardware without a backup of the app data first.** `adb install -r` can erase the data with no warning. `deploy-tv-ip.sh` and `deploy-mobile-usb.sh` back up first and skip a device whose backup failed. Any other install to a real device runs `scripts/backup-app-data.sh <serial> <out.tar.gz>` first. Exception: `deploy-mobile-usb.sh` installs the `localRelease` build, which cannot be backed up, with a warning. Permission to deploy is not permission to skip the backup. See RUN_GUIDE.md → "Backup & Restore".
- **Never uninstall or clear app data** (`adb uninstall`, `pm clear`) to fix a deploy. An install over the app on an emulator is fine. `scripts/uninstall-app.sh` is the only approved uninstall. `./gradlew connectedAndroidTest` uninstalls the app on every connected device: run it on one emulator only (`ANDROID_SERIAL`).
- After a `NoClassDefFoundError` that follows changes across modules, the DEX is stale. Run `./gradlew clean` in `code/` and deploy again.
- To find devices, run `adb mdns services` first, and `arp -a` only if it finds nothing. Identify a device by `getprop ro.build.characteristics` or `adb devices -l`, never by IP address or port.

---

## In-Depth Documentation

[docs/README.md](docs/README.md) lists the documents in `docs/`.

### Documentation Updates

A doc change goes in the same commit as the change it describes.

- Update the user docs only when behaviour that users see changes. `docs/user/FEATURES.md` is the one full description of what the app does: put the details there. `docs/user/USER_GUIDE.md` is a short start with links into FEATURES.md. Change it only when the first steps or its list of topics change.
- A release note is one sentence for each change, in `RELEASE_NOTES.md` under `## Unreleased`: `- (TV, Phone) **TMDB link and keywords:** the Details tab shows TMDB's keywords and a link to the title's TMDB page.` It says what changed, not how it works. The details go in FEATURES.md. `scripts/check-release-notes.py` checks the bullets under `## Unreleased` in CI and before a push: one line, one sentence, a bold label, and a tag from the list below in this order. The file has one section for each day. A release merges the Unreleased notes into its day's section (`scripts/merge-release-notes.py`), so write only what is new since the last release.
- Start each release-note bullet with the parts it changes, in brackets: `(TV)`, `(Phone)`, `(TV, Phone)`, `(Sync server)`, `(Docs)` or `(Developers)`.
- Update a developer doc (`docs/developer/`, this file) only when what it describes changes.
- Outside the release notes, use bold in docs only for a UI name that the reader must find and for a warning, and use a bracket only for a short example, a unit or an abbreviation. Do not use long dashes (—), plan codes, slogans, or words that describe the app as a person.

### Schema Changes

**Every Room migration updates `docs/developer/DATABASE_SCHEMA.md` in the same commit.** A migration is a new `MIGRATION_n_n+1`, a version bump, or a new entity, column or index. Update:

- The database's `**Version:**` line, and the migration history in the section's intro. Add the new entry.
- For a new table, a full section: every column with type and description, the primary key and each index.
- Each new SharedPreferences key in the §4 scalar-keys table. Backfill or purge flags such as `watch_state_migrated_v1` go there too.
- For a replaced SharedPreferences blob, remove its §4 key and add a **Retired:** note that names the new table and its backfill hook.

Commit the generated Room schema (`code/core/network/schemas/<database class>/<version>.json`, for `xtream_v2.db` and `providers.db`) with the migration. CI fails when a build leaves a change there or finds a blanket `fallbackToDestructiveMigration(`.

### Plans

- Plan multi-phase work in writing before you build it, in `docs/plans/YYYYMMDD_<kebab-case-topic>-plan.md`, indexed in [`docs/plans/README.md`](docs/plans/README.md).
- A plan states its status at the top and keeps it current while the work runs. Multi-lane work uses a Progress table.
- A finished or abandoned plan goes to a private archive. Before you archive a plan, move what it still records as live (a known problem, a deferred follow-up) into the standing docs.
- Code comments never name a plan, a phase or a plan item ID (for example `R-05` or `CT-D7`). A comment says why the code is so, in words that stay true after the plan is archived. When you change a comment that names a plan, rewrite it without the plan. `scripts/check-plan-refs.py` fails when the count of such comment lines goes up. Lower its `BASELINE` when you remove some.
- The archive is a record of the past, not a reference: the standing docs and the code hold what is true now. Do not read or search `docs/plans/archive/` unless the task is about a past decision.

---

## Performance Rules

The incidents behind these rules are in [DEVELOPING.md → Performance Lessons](docs/developer/DEVELOPING.md#performance-lessons).

- A catalogue hash covers content only, never list position: `computeHash` leaves out `num`, and a moved row gets `updateNums`. Sync code never writes a catalogue row with a bare `insertAll`. Use `insertKeepingDetailCache`. Since v34, image addresses (`streamIcon`, `cover`, `backdropPath`) are stored without their source's common start. Read and write them only through the catalogue DAOs, which join the start back and take it out (DATABASE_SCHEMA.md → "Image addresses (v34)").
- A content hash (`contentHash`) never includes the hash field itself.
- SharedPreferences JSON is expensive to read. Never read it in a hot path, a loop or per item without an in-memory cache.
- Do not run a linear scan inside a loop. Get per-item data with one indexed query into a map (`getPlaybackPositions(contentType)`).
- In Compose, use `collectAsStateWithLifecycle()`, not `collectAsState()`. Hoist allocations that do not depend on recomposition state (`Color.copy()`, `Brush.verticalGradient()`, `ButtonDefaults.colors()`, `FilterChipDefaults.filterChipColors()`, `System.currentTimeMillis()`, `Date()`) into `remember {}` or an outer scope.
- Check `providerData["isCategoryRef"]` before you pick a favourite target type on a long press.
- When a query combines an FTS `rowid IN (… MATCH …)` with another `IN` list on an indexed column, run `EXPLAIN QUERY PLAN` on a full-size catalogue with a short common prefix before you ship it. A unary plus (`+s.categoryId`) stops SQLite from using that index.
