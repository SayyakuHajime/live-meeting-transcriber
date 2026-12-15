# Mobile UI Learnings

Grounded reference notes distilled for the Android (and future iOS) client of Live Meeting Transcriber.

## Source: *I Tested Every Mobile Browser to Find the BEST UI* — Juxtopposed (2026-12-14)

- **URL:** <https://www.youtube.com/watch?v=FRqL5bRGd8o> (27:14; reviews 24 mobile browsers — Chrome, Safari, Firefox, Samsung Internet, Edge, Brave, DuckDuckGo, Ecosia, UC, Arc Search, Comet, Aloha, Opera/GX/Mini, Quetta, Orion, Quiche, Gear, Vivaldi, Sleipnir, Soul, Via — plus a "Frankenbrowser" synthesis).
- **Extraction note:** Captions returned HTTP 429 from YouTube timedtext during capture; chapters and description were pulled directly via `yt-dlp`, and key takeaways were synthesized from public summary coverage.

### Core mobile UI principles

1. **One-handed thumb ergonomics (bottom bar wins):**
   - Modern phones (e.g., Galaxy S24 Ultra) are tall; primary navigation and frequent controls belong in the bottom thumb zone, not stretched to the top corners.
2. **Content first, zero clutter:**
   - The best mobile UIs get out of the way of the content. Crowding the screen with ornamental cards, forced AI buttons, feeds, or aggressive onboarding ruins usability.
3. **Avoid desktop feature bloat:**
   - Cramming every desktop tool into a mobile viewport hurts scanability and speed. Use progressive disclosure so secondary controls stay tucked away until needed.
4. **Native fluency with a distinct identity:**
   - Respect OS conventions and system surfaces while keeping a coherent, recognizable visual language rather than generic templates.

### Applied to Live Meeting Transcriber (`android/`)

- **Already aligned:**
  - Bottom navigation bar on phones (adaptive rail only on wide/short windows).
  - Full-width bottom **Start live / Stop** pill on `ViewerScreen` and bottom-anchored **Last meeting** row on `HomeScreen`.
  - Chrome-free editorial live view (captions are the entire screen; no ornamental cards).
  - Native Android 17 / One UI 9 surfaces (promoted Live Update, Glance widgets, Quick Settings tile, edge-to-edge).
- **Watchlist for next UI pass:**
  - `ViewerScreen` and `MeetingDetailScreen` currently place `Aa` (text size), `Copy`, and `Share` in the top app bar; on tall devices like the S24 Ultra, moving or mirroring frequent live controls into a compact bottom action bar/sheet will improve one-handed reach.
  - When adding Phase A3/A3d (on-device ASR & optional cloud engine), keep engine selection and API keys inside Settings (progressive disclosure) rather than adding extra toggles or banners to Home/Live.
