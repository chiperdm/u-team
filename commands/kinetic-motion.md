# /kinetic-motion
Implement high-performance kinetic motion, harmonic spring physics, and fluid gestures for Web, Compose, or Flutter with velocity hand-off and 120 FPS guarantees.

**Agents:** compose-ui-engineer or flutter-engineer or web-frontend-engineer, ui-ux-designer, performance-engineer
**Skills:** `compose-motion-gestures`, `flutter-motion-gestures`, `web-motion-scroll`, `design-system-tokens`, `performance-profiling-budgets`

## Steps
1. Identify target platform (Web / Compose / Flutter) and inspect current gesture/animation baselines.
2. Define physical spring parameters (stiffness, damping, mass) in `tokens.json` and generate code tokens.
3. Implement pilot kinetic surface with touch velocity hand-off and draw-phase/repaint isolation.
4. Add logarithmic rubber-band boundaries and subtle haptic cues for detents and thresholds.
5. Provide reduced-motion fallback (`prefers-reduced-motion` / `disableAnimations` / `ANIMATOR_DURATION_SCALE`).
6. Profile frame times (p95 <= 8.33 ms for 120 Hz, <= 16.6 ms for 60 Hz) and zero layout-rebuild storms.

## Output
Kinetic component code, generated motion tokens, frame timing report, and reduced-motion verification.

## Guardrail
Never animate layout properties (width, height, margin); animate purely through GPU transform matrices and opacity. State "not run" if no physical device was available for profiling.
