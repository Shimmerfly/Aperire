## Summary

<!-- What changed and WHY (1–5 sentences). Describe the actual net diff, including any removed or changed user-facing behavior. -->

## Related Issues

<!-- Features (`feat`) must link an issue (e.g. "Closes #123" or full issue URL).
     Directional UI/interaction changes must link the issue or discussion where direction was agreed.
     Small self-contained bug fixes without an existing issue: write "N/A — self-contained fix" and describe the bug briefly. -->

## UI Evidence

<!-- Pure text/string copy changes (strings*.xml), pure logic/data/parser changes, tests and build scripts: write "N/A".
     Visible UI changes (color, typography, shape, icons, component appearance or layout): attach Before/After screenshots.
     Component or theme changes: include both light and dark (OLED/Pure Dark) where applicable, showing the changed components/strings.
     Motion, gesture, transition or anchor-placement changes: attach a short screen recording (video or GIF) in addition to or instead of screenshots. -->

## Verification

<!-- Fill in what you ACTUALLY ran and observed. Compilation alone does not prove UI or motion correctness. -->

- Local commands run:
- Device / emulator & Android version:
- Manual steps tested:

## Persistence & Breaking Impact

<!-- Room / DataStore / .aperire backup / public Kit API changes and how existing user data is preserved non-destructively. If none, write "None". -->

## Checklist

- [ ] PR is based on recent `main` and installs/launches cleanly over an existing debug build.
- [ ] This PR addresses one concern (UI styling changes are not mixed with unrelated navigation, state, or renaming churn).
- [ ] No dead code or unreferenced new resources (unused composables, fonts, strings, icons).
- [ ] UI evidence above matches the actual visual change (screenshots for visual changes, recordings for motion/gestures), or N/A is justified by a pure non-visual change.
- [ ] Verification above lists the exact commands, device/environment, and manual steps I actually ran.
