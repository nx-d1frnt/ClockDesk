# ClockDesk screensaver · Material 3 Expressive concept

Editable source: ClockDesk-Expressive.figcraft. Four static frames; no Android behavior has been changed.

## Adaptive layout intent
Use available window size, not device orientation alone. Proposed starting rule: two columns when width >= 840 dp and height >= 480 dp; otherwise a single column. Frame dimensions are design units, not Android dp requirements. In compact height, show time on one line and collapse secondary information. At increased font scale, wrap the date and hide decorative content before reducing readable text. Keep 24–48 dp safe padding plus the maximum movement range and system insets. Reserve the widest tabular time bounds so digit changes cannot clip.

Landscape: large stacked time on the left, date, status and media on the right. Portrait: centered date and clock, status row, media footer. Missing media removes its container. Alarm and weather collapse independently. Settings belong in the application, not on the passive screensaver.

## Proposed burn-in controls
- Master switch; defaults shown are concept choices, not validated hardware presets.
- Whole-content shift: every 60 seconds, constrained to safe content bounds; proposed low / medium / high ranges ±4 / ±8 / ±16 dp. Include all persistent chips and artwork. Small shifts alone do not protect interiors of thick clock digits.
- Composition change every 15 minutes: alternate genuinely different clock positions and arrangements, not a small oscillation. Reflow to fit the current window.
- Scheduled dimming, default proposal 23:00–07:00, with configurable brightness and an optional ambient-light input.
- Black background at night, most useful on OLED. Reduce foreground luminance too.
- Hide weather and media after five minutes, configurable.
- Pause animation and timers when the dream stops. Avoid a fixed always-visible protection badge.

These measures reduce cumulative static exposure; they do not guarantee prevention of burn-in. Moving a decorative wave or changing hue alone is insufficient. Night frame is a visual concept; actual screen brightness is a separate device/window setting.

## Typography and reproduction
Clock: Cherry Bomb One, bundled in app/src/main/res/font/cherry_bomb_one.ttf. Date: Google Sans Flex. Supporting text: Inter. The script loads repository fonts before exporting. If the desktop editor substitutes fonts, load/install those font families. Run create.py from any directory with figcraft-cli available to regenerate native source and verified PNG exports.

Material reference: https://m3.material.io/ and https://developer.android.com/develop/ui/compose/designsystems/material3
