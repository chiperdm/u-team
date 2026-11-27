# Workflow: Kinetic Motion Rollout
1. Baseline: record current FPS and frame render times during scroll and gestures.
2. Motion Tokens: define spring parameters (`snappy`, `bouncy`, `smooth`) in `tokens.json`; run `gen_tokens.py`.
3. Pilot ONE interaction (sheet drag, list item reorder, or dismissible card) using the platform skill (`compose-motion-gestures`, `flutter-motion-gestures`, `web-motion-scroll`).
4. Preserve velocity: verify `VelocityTracker` or drag end velocity feeds smoothly into `SpringSimulation` / `Animatable.animateTo`.
5. Isolate rendering: verify draw-phase execution (`graphicsLayer` in Compose, `RepaintBoundary` in Flutter, GPU compositor layers in Web).
6. Accessibility check: verify reduced-motion fallback provides instant state transitions or subtle opacity fades.
7. Performance verification: frame timings p95 <= 8.33 ms (120 Hz) / <= 16.6 ms (60 Hz), zero layout recalculations during motion.
8. Expand to secondary interactions; document spring tokens in project ADR.
