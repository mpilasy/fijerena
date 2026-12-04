# Liquid glass on newer phones

**Status:** Planned 2026-12-04, not started. Decision LG-D1 waits for the user.

## Goal

On phones with Android 13 (API 33) or newer, a floating surface can bend and tint what is behind
it, in the style of Apple's Liquid Glass. Older phones and every TV keep today's frosted look
(Haze). The look is a pilot: the user judges it on the OnePlus before it spreads.

## What exists

- Frosted surfaces use the Haze library (blur and tint of the content behind).
- Both apps support Android 9 and newer. A custom shader (AGSL `RuntimeShader`) needs API 33.
- The phone bottom bar, the player controls and dialogs float over content.

## Expected value

Small. The surfaces float over dark navy lists, where bending looks almost the same as the blur
that exists. The effect shows best over video, which is also its highest cost (a redraw each frame
on a phone that already plays slow streams). Content (artwork, spacing) gives more visual change.

## Phases

| # | Phase | Notes |
|---|---|---|
| LG-1 | Pilot on the phone bottom bar | AGSL shader fed by the backdrop that Haze already captures; chosen by `Build.VERSION.SDK_INT >= 33`; Haze below. One switch to remove it. |
| LG-2 | Measure | Frame time and battery on the OnePlus over a list and over live video; a mid-range emulator check. |
| LG-3 | Decide | The user judges the look on the phone. Spread to the player controls and dialogs only if it is kept. |

## Decisions

| # | Question | Options |
|---|---|---|
| LG-D1 | Build the pilot at all? | Yes after the mobile data fix (recommended); no. |
| LG-D2 | A Settings switch for the effect? | Only if LG-2 shows a cost; Look and Feel changes need a user decision. |

## Out of scope

TV (focus clarity matters more than effects), phones below API 33, lists and posters.
