---
name: flutter-motion-gestures
description: "Implement fluid motion, spring physics and interactive gestures in Flutter: SpringSimulation with velocity hand-off, rubber-band drag physics, custom ScrollPhysics, Hero flightShuttleBuilder morphing, RepaintBoundary render isolation, and 120 FPS Impeller optimization. Use for pull/swipe interactions, bouncy spring sheets, fluid card dismissals, custom scroll overscroll or any 'make it feel alive' request in Flutter."
domain: flutter
---

# Flutter Motion & Kinetic Gestures Standard

Fluid Flutter motion is rooted in physical simulations rather than canned duration curves. Interactive UI elements must inherit finger velocity on touch release, respond elastically at boundary constraints, and execute inside isolated render layers (`RepaintBoundary`) without triggering entire widget tree rebuilds.

```
Motion Budget & Constants (Impeller 60-120 Hz):
• Snappy Feedback: SpringDescription(mass: 1.0, stiffness: 450.0, damping: 28.0) // ζ ≈ 0.66
• Sheet / Modal Entrance: SpringDescription(mass: 1.0, stiffness: 280.0, damping: 24.0) // ζ ≈ 0.72
• Critical Damping (No bounce): SpringDescription(mass: 1.0, stiffness: 350.0, damping: 37.4) // ζ = 1.0
• Frame budget: 8.33 ms (120 Hz) / 16.6 ms (60 Hz). No widget rebuilds inside ticker loops.
```

---

## 1. Physical Simulation with `SpringSimulation` & Velocity Hand-Off

Raw `CurvedAnimation` with fixed durations feels artificial because it ignores the momentum of the user's gesture. When a user releases a touch drag, extract the velocity from `DragEndDetails` and launch an interactive `SpringSimulation`:

```dart
import 'package:flutter/material.dart';
import 'package:flutter/physics.dart';

class InteractiveSpringCard extends StatefulWidget {
  final Widget child;
  const InteractiveSpringCard({super.key, required this.child});

  @override
  State<InteractiveSpringCard> createState() => _InteractiveSpringCardState();
}

class _InteractiveSpringCardState extends State<InteractiveSpringCard>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  Alignment _dragAlignment = Alignment.center;

  // Spring physical specification: Mass 1.0, Stiffness 380, Damping 26
  static const _spring = SpringDescription(
    mass: 1.0,
    stiffness: 380.0,
    damping: 26.0,
  );

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(vsync: this);
    _controller.addListener(() {
      setState(() {
        _dragAlignment = Alignment(0, _controller.value);
      });
    });
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _runSpringAnimation(Offset pixelsPerSecond, Size size) {
    // Convert release velocity from pixels/sec to unit coordinate space [-1, 1]
    final unitsPerSecondY = pixelsPerSecond.dy / (size.height / 2);
    final unitVelocity = unitsPerSecondY;

    // Simulation runs from current offset to resting origin (0.0)
    final simulation = SpringSimulation(
      _spring,
      _dragAlignment.y, // Current start value
      0.0,              // Target value (rest)
      -unitVelocity,    // Initial kinetic velocity
    );

    _controller.animateWith(simulation);
  }

  @override
  Widget build(BuildContext context) {
    final size = MediaQuery.of(context).size;

    return GestureDetector(
      onPanDown: (details) {
        _controller.stop(); // Stop any ongoing spring immediately without snapping
      },
      onPanUpdate: (details) {
        setState(() {
          // Logarithmic rubber-band resistance when dragged past boundary
          final rawDelta = details.delta.dy / (size.height / 2);
          final currentY = _dragAlignment.y;
          final resistance = currentY.abs() > 0.6 ? 0.35 : 1.0;
          _dragAlignment += Alignment(0, rawDelta * resistance);
        });
      },
      onPanEnd: (details) {
        _runSpringAnimation(details.velocity.pixelsPerSecond, size);
      },
      child: Align(
        alignment: _dragAlignment,
        child: RepaintBoundary(
          child: widget.child,
        ),
      ),
    );
  }
}
```

---

## 2. Render Layer Isolation & 120 FPS Discipline

Ticking an animation must never call `setState()` at the root or parent widget. Use `AnimatedBuilder` or `ListenableBuilder` and pass the subtree into the `child:` parameter so it is created once and only transformed on the compositor:

```dart
// BAD: Rebuilds EntireExpensiveCard and its children 120 times per second!
AnimatedBuilder(
  animation: _controller,
  builder: (context, child) {
    return Transform.scale(
      scale: _controller.value,
      child: const EntireExpensiveCard(), // Rebuilt every frame!
    );
  },
)

// GOOD: Zero rebuilds! Only the Transform Matrix is recalculated
AnimatedBuilder(
  animation: _controller,
  child: const EntireExpensiveCard(), // Created ONCE, reused every frame
  builder: (context, cachedChild) {
    return RepaintBoundary(
      child: Transform.scale(
        scale: _controller.value,
        child: cachedChild,
      ),
    );
  },
)
```

Rules:
1. Animate only `Transform`, `Opacity`, and shader uniforms. Never animate `Container(width: ...)`, `padding:`, or layout constraints during gesture sweeps.
2. Wrap fast-moving animated surfaces in `RepaintBoundary` to prevent raster repainting of static background or sibling widgets.

---

## 3. Kinetic Swipe-to-Dismiss with Rotation & Trajectory

Create tactile card dismissals (like Telegram message actions or Tinder-style cards) where swipe displacement naturally rotates and fades the item:

```dart
class KineticDismissibleCard extends StatefulWidget {
  final Widget child;
  final VoidCallback onDismissed;

  const KineticDismissibleCard({
    super.key,
    required this.child,
    required this.onDismissed,
  });

  @override
  State<KineticDismissibleCard> createState() => _KineticDismissibleCardState();
}

class _KineticDismissibleCardState extends State<KineticDismissibleCard>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  Offset _dragOffset = Offset.zero;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController.unbounded(vsync: this);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final screenWidth = MediaQuery.of(context).size.width;

    return GestureDetector(
      onHorizontalDragUpdate: (details) {
        setState(() {
          _dragOffset += details.delta;
        });
      },
      onHorizontalDragEnd: (details) {
        final velocityX = details.velocity.pixelsPerSecond.dx;
        final dismissThreshold = screenWidth * 0.4;

        if (_dragOffset.dx.abs() > dismissThreshold || velocityX.abs() > 800) {
          // Fling offscreen
          final targetX = _dragOffset.dx >= 0 ? screenWidth * 1.5 : -screenWidth * 1.5;
          final simulation = FrictionSimulation(0.02, _dragOffset.dx, velocityX);
          _controller.animateWith(simulation).then((_) => widget.onDismissed());
        } else {
          // Snap back with spring
          final spring = SpringSimulation(
            const SpringDescription(mass: 1.0, stiffness: 340.0, damping: 24.0),
            _dragOffset.dx,
            0.0,
            velocityX,
          );
          _controller.animateWith(spring);
          _controller.addListener(() {
            setState(() {
              _dragOffset = Offset(_controller.value, 0);
            });
          });
        }
      },
      child: Transform(
        alignment: Alignment.center,
        transform: Matrix4.identity()
          ..translate(_dragOffset.dx, _dragOffset.dy * 0.2)
          ..rotateZ(_dragOffset.dx / (screenWidth * 8)), // Dynamic tilt angle
        child: Opacity(
          opacity: (1.0 - (_dragOffset.dx.abs() / (screenWidth * 1.2))).clamp(0.0, 1.0),
          child: RepaintBoundary(child: widget.child),
        ),
      ),
    );
  }
}
```

---

## 4. Hero Transitions with `flightShuttleBuilder`

Default Flutter `Hero` transitions clip shapes or pop colors mid-flight. Use `flightShuttleBuilder` to interpolate border radii, elevation, and Material surfaces smoothly:

```dart
Hero(
  tag: 'card-${item.id}',
  flightShuttleBuilder: (
    flightContext,
    animation,
    flightDirection,
    fromHeroContext,
    toHeroContext,
  ) {
    final isPush = flightDirection == HeroFlightDirection.push;
    final curvedAnimation = CurvedAnimation(
      parent: animation,
      curve: Curves.fastOutSlowIn,
    );

    return AnimatedBuilder(
      animation: curvedAnimation,
      builder: (context, child) {
        final t = curvedAnimation.value;
        final currentRadius = BorderRadius.lerp(
          BorderRadius.circular(16.0),
          BorderRadius.circular(0.0),
          isPush ? t : 1.0 - t,
        );

        return Material(
          color: Colors.transparent,
          elevation: lerpDouble(4.0, 0.0, t) ?? 0.0,
          borderRadius: currentRadius,
          clipBehavior: Clip.antiAlias,
          child: toHeroContext.widget,
        );
      },
    );
  },
  child: CardThumbnail(item: item),
)
```

---

## 5. Custom `ScrollPhysics` (Rubber-Banding & Bouncing Tuning)

Customize scroll inertia and spring tension for iOS and Android:

```dart
class SnappyBouncingScrollPhysics extends BouncingScrollPhysics {
  const SnappyBouncingScrollPhysics({super.parent});

  @override
  SnappyBouncingScrollPhysics applyTo(ScrollPhysics? ancestor) {
    return SnappyBouncingScrollPhysics(parent: buildParent(ancestor));
  }

  @override
  SpringDescription get spring => const SpringDescription(
    mass: 0.8,      // Lighter feel
    stiffness: 420.0, // Snappier return from overscroll
    damping: 30.0,   // Quick settling without sustained wobble
  );

  @override
  double frictionFactor(double overscrollFraction) {
    // Custom logarithmic deceleration factor for overscroll boundary
    return 0.45 * Math.pow(1.0 - overscrollFraction, 2);
  }
}
```

---

## 6. Accessibility & Reduced Motion Handling

Always check `MediaQuery.of(context).disableAnimations` before running spatial transitions:

```dart
@override
Widget build(BuildContext context) {
  final reduceMotion = MediaQuery.of(context).disableAnimations;

  if (reduceMotion) {
    // Instant snap or subtle crossfade fallback
    return AnimatedCrossFade(
      firstChild: const CollapsedView(),
      secondChild: const ExpandedView(),
      crossFadeState: isExpanded ? CrossFadeState.showSecond : CrossFadeState.showFirst,
      duration: const Duration(milliseconds: 100),
    );
  }

  return AnimatedSpringContainer(isExpanded: isExpanded);
}
```

---

## ## Verify

1. **Flutter DevTools Performance Overlay**:
   - Run in profile mode: `flutter run --profile`.
   - Open Flutter DevTools -> `Performance`.
   - Verify: Both UI thread and Raster thread bars remain well below the red threshold line (8.33 ms on 120 Hz screens, 16.6 ms on 60 Hz).
2. **Track Widget Rebuilds**:
   - In DevTools, enable `Track Widget Rebuilds`.
   - Perform continuous drag and fling gestures.
   - Verify: Only the specific animated leaf widget or `Transform` rebuilds; parent scaffold/list does not re-render.
3. **Touch Interruption Integrity**:
   - Tap mid-flight during spring settling; drag again immediately.
   - Verify: Velocity transfers continuously without sudden teleportation, glitches, or visual jumps.
4. **Impeller Shader Compilation**:
   - On iOS or Android with Impeller enabled, verify zero shader compilation jank frames on initial animation run.

---

## Pitfalls

- **Calling `setState()` inside `AnimationController.addListener()`**: Triggers whole-widget rebuilds on every frame. Use `AnimatedBuilder` with cached `child:`.
- **Forgetting `vsync: this` Lifecycle**: Forgetting `dispose()` on `AnimationController` leaks ticker listeners and causes memory bloat.
- **Animating Layout Properties**: Animating `height`, `width`, or `margin` forces Flutter layout measurement (`performLayout`) every frame. Animate `Transform` and `Matrix4` instead.

## Related
`flutter-liquid-glass`, `flutter-performance-jank`, `flutter-chat-ui`, `design-system-tokens`, `ui-accessibility`.
