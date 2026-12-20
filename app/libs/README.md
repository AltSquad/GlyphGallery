# Optional Nothing GlyphMatrix SDK

This project ships with zero proprietary binaries and compiles out of the box using the built-in circular LED simulator (`25x25 / 489 LEDs` and `13x13 / 137 LEDs`).

To enable direct hardware output on Nothing Phone (3) or Nothing Phone (4a) Pro:
1. Download `glyph-matrix-sdk-2.0.aar` from `Nothing-Developer-Programme/GlyphMatrix-Developer-Kit` on GitHub.
2. Place the `.aar` file in this `app/libs/` folder.
3. Rebuild. `GlyphMatrixBridge` detects `com.nothing.ketchum.GlyphMatrixManager` automatically via reflection.
