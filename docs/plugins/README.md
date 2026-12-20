# Create a Yugen plugin

Open Settings → Plugins → System. Use Import a UI plugin for lagoon.json or ember.json. On first launch this option is on the interface screen. Select another interface on the UI tab to switch back. Installing another file with the same ID asks for confirmation before replacement.

Use Independent plugins on the same Settings screen for drift.json (List animation), pixel.json (Dock icons) or a local TTF or OTF (Font). Each slot accepts one file at a time and can be replaced or removed independently. The font applies to screens using the shared Compose typography. Native text views and explicit fonts keep their own styling.

## UI packs

A version 1 UTF-8 JSON object needs an id, name, version and dock. Make the ID 3–64 lowercase letters, digits, dots, dashes or underscores, starting with a letter. The display name can be 1–40 characters. Limit each manifest to 16,384 characters and the collection to 32 installed packs. These files configure the app's existing renderers. They do not execute code or define arbitrary screens.

- radius sets corners from 0 to 36 dp. Values up to 4 select angular geometry by default. Use shape ROUND or ANGULAR. Legacy geometry names are accepted.
- grounded chooses a bottom-aligned dock. ANGULAR base geometry requires grounded and SOLID. The floating dock accepts GLASS or SOLID. Solid follows light, dark and AMOLED. Tint strength ranges from 0 to 0.35 and takes its hue from the active palette.
- scheme accepts DEFAULT, EXPRESSIVE, MIKU, RENA, FROG, BLUEBERRY, SAKURA, MAMIMI, KANADE, ITSUKA, SHANA, LIME, AMBER, SKY or GETSU. User palette and dock choices override pack defaults.
- Choose either banner (PANELS, CARD, SPOTLIGHT, EDGE) or editorialBanner (KINETIC, MONOLITH, BENTO, CINEMA).
- shelf accepts MULTI, UNCONTAINED, HERO, TONAL or PILL. coverTitle is a boolean.
- font accepts NUNITO, INTER, LEXEND, OPEN_SANS, ATKINSON, OPEN_DYSLEXIC, MERRIWEATHER or MONO.
- icons accepts LUCIDE, TABLER, PHOSPHOR or MATERIAL. motion accepts RISE, FADE or ZOOM.

## Independent components

Icon and motion JSON files are limited to 64 KiB each. Font files are limited to 12 MiB. No network service is required.

Each icon is an 8–32 pixel square string grid. Use # for foreground pixels and . for transparency. Unspecified icons keep their original artwork. Keys include HOME, HISTORY, FAVORITES, LOCAL, EXPLORE, FEED, UPDATED and BOOKMARKS.

List motion uses durationMs from 60 to 800, initial scale from 0.5 to 1, alpha from 0 to 1 and optional rotation from −12 to 12 degrees. Grid items skip rotation to avoid overlap. Device animation preferences and performance mode take priority.

## Interface capabilities

The UI chooser reads installed manifests. Bundled defaults live in android/app/src/main/assets/interfaces. Only downloaded or imported interfaces can be removed. The bundled interfaces are always available, including after upgrading from builds where they could be hidden. Installed files cannot replace reserved bundled IDs.

- shapes optionally overrides the base shape on individual surfaces. Each of settings, reader, player, covers, navigation, details and library accepts ROUND or ANGULAR. For example, use {"reader":"ANGULAR","covers":"ROUND"} as the shapes object.
- header accepts ACTIONS or SEARCH on library screens. SEARCH uses the centered search field with Settings and More actions.
- exploreLayout accepts INLINE, STACKED or SEARCH. SEARCH adds the top search field when header is SEARCH. STACKED puts the feed switch above the action row.
- coverRadius adjusts grid cover corners from 0 to 32 dp. It also changes the title gradient corners.
- joinedActions enables the connected, animated shortcut group in Sources. outlinedFilters selects compact outlined filter chips for the library. Both default to true for a SEARCH header and can be changed separately.
- tonalDock uses the theme surface and primary container for solid navigation. It defaults to true with a SEARCH header.
- navigation lists two to four distinct tabs, in order. Options include HOME, FAVORITES, FEED, HISTORY, EXPLORE, LOCAL, BOOKMARKS and UPDATED. FEED and UPDATED depend on tracking. Include an unconditional tab.
- startup accepts NONE, MARK or LUNAR. NONE is the default for imported packs.
- description provides up to 120 characters for the selection card.

Dropsausage is an independent adaptation of the navigation and header from DropSauce (commit b93ff594). Its search header adapts the upstream MainTopBar component. Older builds may ignore these fields. It does not include DropSauce's search overlay or quick filters.

The Android community browser reads android-plugins/catalog.json. Each entry has a name, description, hex color and a plugin object. Keep the standalone file identical to that object. Only validated manifests can be installed, after confirmation. No executable code is downloaded.

A manifest can expose a switch below its interface card by adding navigationOption alongside navigation. It accepts label, description and a boolean default. Off restores the user’s existing tab order. Dropsausage calls this switch DropHome and enables it by default.
