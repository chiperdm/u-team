import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/physics.dart';

/// U-Team Production Motion Tokens for Flutter
abstract final class AppSprings {
  /// Snappy micro-interactions (buttons, chips, toggles): ζ ≈ 0.66
  static const snappy = SpringDescription(
    mass: 1.0,
    stiffness: 450.0,
    damping: 28.0,
  );

  /// Entrances and modal sheets: ζ ≈ 0.72
  static const sheet = SpringDescription(
    mass: 1.0,
    stiffness: 280.0,
    damping: 24.0,
  );

  /// Bouncy playful components: ζ ≈ 0.54
  static const bouncy = SpringDescription(
    mass: 1.0,
    stiffness: 240.0,
    damping: 16.0,
  );

  /// Critically damped (zero overshoot): ζ = 1.0
  static const smooth = SpringDescription(
    mass: 1.0,
    stiffness: 350.0,
    damping: 37.4,
  );
}

/// Interactive card that tracks touch drag and springs back to center on release,
/// seamlessly inheriting the touch gesture's release velocity.
class InteractiveSpringCard extends StatefulWidget {
  final Widget child;
  final SpringDescription spring;

  const InteractiveSpringCard({
    super.key,
    required this.child,
    this.spring = AppSprings.snappy,
  });

  @override
  State<InteractiveSpringCard> createState() => _InteractiveSpringCardState();
}

class _InteractiveSpringCardState extends State<InteractiveSpringCard>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  Alignment _dragAlignment = Alignment.center;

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

  void _runSpring(Offset pixelsPerSecond, Size size) {
    final unitsPerSecondY = pixelsPerSecond.dy / (size.height / 2);
    final simulation = SpringSimulation(
      widget.spring,
      _dragAlignment.y,
      0.0,
      -unitsPerSecondY,
    );
    _controller.animateWith(simulation);
  }

  @override
  Widget build(BuildContext context) {
    final size = MediaQuery.of(context).size;

    return GestureDetector(
      onPanDown: (_) => _controller.stop(),
      onPanUpdate: (details) {
        setState(() {
          final rawDelta = details.delta.dy / (size.height / 2);
          final currentY = _dragAlignment.y;
          // Logarithmic rubber-band resistance when dragged past boundary
          final resistance = currentY.abs() > 0.5 ? 0.35 : 1.0;
          _dragAlignment += Alignment(0, rawDelta * resistance);
        });
      },
      onPanEnd: (details) {
        _runSpring(details.velocity.pixelsPerSecond, size);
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

/// Custom bouncing scroll physics tuned for high-refresh 120 FPS screens.
class SnappyBouncingScrollPhysics extends BouncingScrollPhysics {
  const SnappyBouncingScrollPhysics({super.parent});

  @override
  SnappyBouncingScrollPhysics applyTo(ScrollPhysics? ancestor) {
    return SnappyBouncingScrollPhysics(parent: buildParent(ancestor));
  }

  @override
  SpringDescription get spring => const SpringDescription(
    mass: 0.85,
    stiffness: 420.0,
    damping: 30.0,
  );

  @override
  double frictionFactor(double overscrollFraction) {
    return 0.45 * math.pow(1.0 - overscrollFraction, 2);
  }
}
