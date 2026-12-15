# Yugen UI packs patch

Unzip over `Yugen-main/` (paths match the repo). Build: `cd android && ./gradlew assembleDebug`. NOT compiled by the author (no Android toolchain available): send the first build log if anything fails.

## What it adds
- **Settings > Plugins** (Personalisation group), five tabs like desktop: UI, Fonts, Icons, Animation, System.
- **UI packs** that change structure, not just paint:
  - **Yugen** (default): floating bottom bar.
  - **Shinkai** (switch on the Yugen card): floating rounded side rail with tonal pill, titles on covers, terminal boot splash with torii wordmark.
  - **Yomi**: flat labelled side navigation pane, 4/8/12 dp corners, titles under covers, Open Sans (stand-in for Segoe UI), ring-spinner splash.
  - **Getsu** (from Zangetsu): near-black #0B0B0F/#131319/#20212A surfaces, coral #FF4D57, Inter, 22 dp cards, rounded glass-style dock, and Zangetsu's own mark cut into place on startup (path data ported from Zangetsu, GPL-3.0, same licence as Yugen).
- **Settings in Zangetsu's layout for every UI**: labelled groups (Account & connectivity, Content & media, Personalisation, Reading & playback, General), one rounded card per group, flat rows, hairline dividers, 40 dp icon badge, chevrons. Sub-screens inherit it.
- Fonts tab (8 fonts, whole app), Icons tab (Lucide, Tabler, Phosphor, Material Symbols for the nav bar), list entrance animations (Rise/Fade/Zoom), Performance mode.

## Known limits
- Side rail on phones reuses the existing tablet rail layout (`activity_main_rail.xml`); expect spacing fixes after a first look on a device.
- Yomi's pane is always labelled; it does not collapse/expand from a hamburger yet.
- Getsu keeps Yugen's bottom bar mechanics (shape/colours only); Zangetsu's separate mode bar is not ported.
- Anime player, widgets and settings search ignore packs for now.
- Hero banners, details page and home carousels are not restructured per pack yet.
