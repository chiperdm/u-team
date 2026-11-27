---
name: compose-motion-gestures
description: "Implement fluid motion and gestures in Jetpack Compose: velocity-preserving spring physics, draw-phase optimization (zero recomposition), AnchoredDraggable with rubber-banding, Shared Transition Layout (sharedElement/sharedBounds), Modifier.animateItem, Android 14+ Predictive Back, and haptic choreography. Use for pull/swipe interactions, morphing UI, sliding indicators, bottom sheets, onboarding or any 'make it feel alive' request in Kotlin."
domain: android
---

# Jetpack Compose Motion & Kinetic Gestures Standard

Compose motion must be physically continuous, interruptible at any millisecond, and deferred entirely to the draw phase. At 120 Hz (8.33 ms frame budget), animations that trigger layout passes or recomposition cause dropped frames and device thermal throttling.

```
Tactile Motion Spec:
• Micro-interaction (buttons, switches, chips): spring(dampingRatio = 0.8f, stiffness = 450f)
• Sheet / Drawer / Dialog entrance: spring(dampingRatio = 0.85f, stiffness = 320f)
• Overshoot / Bouncy playful items: spring(dampingRatio = 0.65f, stiffness = 280f)
• Layout morphing / Shared bounds: spring(dampingRatio = 0.9f, stiffness = 380f)
```

---

## 1. Zero-Recomposition Rule: Draw-Phase Execution

Never read animated state directly in the composition body or pass raw animated values into `Modifier.offset(x.dp, y.dp)` or `Modifier.size(...)`. Doing so forces 120 recompositions per second across the entire composable subtree.

Always defer reads to the **draw phase** or **layout phase** via lambdas:

```kotlin
// BAD: Recomposes whole tree every single frame (8.33ms)
val scale by animateFloatAsState(if (pressed) 0.95f else 1f, label = "badScale")
Box(modifier = Modifier.scale(scale)) // Recomposition storm!

// GOOD: Zero recomposition! Evaluated purely in render pass
val scale = remember { Animatable(1f) }
Box(
    modifier = Modifier.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        // Hardware acceleration hint
        cameraDistance = 12f * density
    }
)

// GOOD: Layout offset deferred to layout measurement phase
val offsetX = remember { Animatable(0f) }
Box(
    modifier = Modifier.offset {
        IntOffset(x = offsetX.value.roundToInt(), y = 0)
    }
)
```

---

## 2. Velocity-Preserving Spring Physics & Interruptibility

When a user releases a touch gesture or interrupts an ongoing animation, the new animation **must inherit the current instantaneous velocity**. Clamping velocity to zero causes an abrupt, unnatural visual jerk.

```kotlin
@Composable
fun InteractiveFlingSurface(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val decay = rememberSplineBasedDecay<Float>()

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .pointerInput(Unit) {
                coroutineScope {
                    while (true) {
                        // 1. Await initial touch down
                        val pointerId = awaitPointerEventScope { awaitFirstDown().id }
                        // Stop any ongoing animation immediately without snapping
                        offsetX.stop()

                        val velocityTracker = VelocityTracker()

                        // 2. Track drag delta
                        awaitPointerEventScope {
                            horizontalDrag(pointerId) { change ->
                                val dragDelta = change.positionChange().x
                                launch {
                                    // Apply rubber-banding if dragging past limit
                                    val current = offsetX.value
                                    val resistedDelta = if (abs(current) > 400f) dragDelta * 0.35f else dragDelta
                                    offsetX.snapTo(current + resistedDelta)
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                            }
                        }

                        // 3. Touch released: extract velocity and hand off to spring or decay
                        val velocity = velocityTracker.calculateVelocity().x
                        val dismissThreshold = 350f

                        launch {
                            if (abs(offsetX.value) > dismissThreshold || abs(velocity) > 1200f) {
                                // Fling offscreen preserving kinetic momentum
                                val targetX = if (velocity >= 0 && offsetX.value >= 0) 1200f else -1200f
                                offsetX.animateTo(
                                    targetValue = targetX,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    initialVelocity = velocity
                                )
                                onDismiss()
                            } else {
                                // Snap back with physical bounce preserving velocity
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    initialVelocity = velocity
                                )
                            }
                        }
                    }
                }
            }
    )
}
```

---

## 3. AnchoredDraggable with Elastic Rubber-Banding

For swipeable sheets, drawer components, or reveal actions, use Compose Foundation's `AnchoredDraggableState` with customized rubber-band decay for overdrag:

```kotlin
enum class DragAnchor { Collapsed, HalfExpanded, Expanded }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RubberBandSheet(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val state = remember {
        AnchoredDraggableState(
            initialValue = DragAnchor.Collapsed,
            positionalThreshold = { distance: Float -> distance * 0.45f },
            velocityThreshold = { with(density) { 150.dp.toPx() } },
            snapAnimationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            decayAnimationSpec = splineBasedDecay(density)
        )
    }

    val maxHeightPx = with(density) { 600.dp.toPx() }
    val halfHeightPx = with(density) { 300.dp.toPx() }

    LaunchedEffect(density) {
        state.updateAnchors(
            DraggableAnchors {
                DragAnchor.Collapsed at maxHeightPx
                DragAnchor.HalfExpanded at halfHeightPx
                DragAnchor.Expanded at 0f
            }
        )
    }

    // Trigger subtle haptic tick upon settling into an anchor
    LaunchedEffect(state.currentValue) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Box(
        modifier = modifier
            .offset {
                val rawOffset = state.requireOffset()
                // Apply logarithmic resistance when pulled above upper anchor (0f)
                val resistedOffset = if (rawOffset < 0f) {
                    val tension = 180f
                    -(tension * abs(rawOffset) / (tension + abs(rawOffset)))
                } else {
                    rawOffset
                }
                IntOffset(0, resistedOffset.roundToInt())
            }
            .anchoredDraggable(
                state = state,
                orientation = Orientation.Vertical
            )
    ) {
        content()
    }
}
```

---

## 4. Shared Element Transitions (Compose 1.7+)

Seamlessly morph list thumbnails into detailed screen views using `SharedTransitionLayout` with custom `SpatialExpressiveSpring` bounds transforms:

```kotlin
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedElementDemo(
    showDetails: Boolean,
    onToggle: () -> Unit
) {
    SharedTransitionLayout {
        AnimatedContent(
            targetState = showDetails,
            transitionSpec = {
                fadeIn(animationSpec = tween(280)) togetherWith
                fadeOut(animationSpec = tween(280))
            },
            label = "sharedNavigation"
        ) { isDetail ->
            if (isDetail) {
                // Detail Fullscreen Screen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .sharedBounds(
                            rememberSharedContentState(key = "card-container"),
                            animatedVisibilityScope = this@AnimatedContent,
                            boundsTransform = { _, _ ->
                                spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            }
                        )
                        .clickable { onToggle() }
                ) {
                    Text(
                        text = "Detail View",
                        modifier = Modifier.sharedElement(
                            rememberSharedContentState(key = "card-title"),
                            animatedVisibilityScope = this@AnimatedContent
                        )
                    )
                }
            } else {
                // List Item Thumbnail
                Card(
                    modifier = Modifier
                        .size(width = 240.dp, height = 140.dp)
                        .sharedBounds(
                            rememberSharedContentState(key = "card-container"),
                            animatedVisibilityScope = this@AnimatedContent
                        )
                        .clickable { onToggle() }
                ) {
                    Text(
                        text = "Card Title",
                        modifier = Modifier.sharedElement(
                            rememberSharedContentState(key = "card-title"),
                            animatedVisibilityScope = this@AnimatedContent
                        )
                    )
                }
            }
        }
    }
}
```

---

## 5. List Item Placement & Reordering (`Modifier.animateItem`)

In Compose 1.7+, use `Modifier.animateItem()` (replacing deprecated `animateItemPlacement()`) to animate additions, removals, and reordering in `LazyColumn`/`LazyRow`:

```kotlin
@Composable
fun AnimatedMessageList(messages: List<MessageItem>) {
    LazyColumn {
        items(
            items = messages,
            key = { it.id } // Stable key is MANDATORY
        ) { message ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = tween(durationMillis = 220),
                        placementSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        fadeOutSpec = tween(durationMillis = 180)
                    )
            ) {
                MessageBubble(message)
            }
        }
    }
}
```

---

## 6. Android 14+ Predictive Back Gesture

Enable fluid edge-swipe transitions where the user sees the previous screen scale up while the current screen gracefully shrinks:

```kotlin
@Composable
fun PredictiveBackContainer(
    onBackConfirmed: () -> Unit,
    content: @Composable () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val swipeEdge = remember { mutableIntStateOf(0) }

    PredictiveBackHandler { backEventStream ->
        try {
            backEventStream.collect { backEvent ->
                swipeEdge.intValue = backEvent.swipeEdge
                progress.snapTo(backEvent.progress)
            }
            // Gesture confirmed: complete navigation
            onBackConfirmed()
        } catch (e: CancellationException) {
            // Gesture cancelled: spring smoothly back to resting position
            coroutineScope.launch {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value
                val scale = 1f - (p * 0.08f)
                scaleX = scale
                scaleY = scale
                val sign = if (swipeEdge.intValue == BackEventCompat.EDGE_LEFT) 1 else -1
                translationX = (sign * p * 60f) * density
                shape = RoundedCornerShape((p * 28f).dp)
                clip = p > 0.01f
                alpha = 1f - (p * 0.15f)
            }
    ) {
        content()
    }
}
```

---

## 7. Reduced Motion Support

Respect Android developer settings (`ANIMATOR_DURATION_SCALE = 0f`):

```kotlin
@Composable
fun rememberIsReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val resolver = context.contentResolver
        val durationScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        durationScale == 0f
    }
}

// Ergonomic helper choosing instant snap under reduced motion
@Composable
fun <T> responsiveSpring(
    dampingRatio: Float = Spring.DampingRatioMediumBouncy,
    stiffness: Float = Spring.StiffnessMedium
): AnimationSpec<T> {
    val reduced = rememberIsReducedMotion()
    return if (reduced) snap() else spring(dampingRatio, stiffness)
}
```

---

## ## Verify

1. **Recomposition Tracker**:
   - In Android Studio Layout Inspector, enable `Recomposition Counts`.
   - Run gesture sweeps and spring releases.
   - Verify: Recomposition count remains completely frozen (0 increments) during active animation frames.
2. **Frame Time Metrics**:
   - Run Macrobenchmark with `FrameTimingMetric`.
   - Verify: Frame duration p95 <= 8.33 ms (120 Hz) or <= 16.6 ms (60 Hz). No dropped frames in Perfetto traces during sheet drags.
3. **Touch Interruption**:
   - Mid-flight interrupt: Repeatedly tap or catch moving elements before they settle.
   - Verify: Velocity is smoothly adopted without visual snapping, pops, or position resets.
4. **Duration Scale**:
   - In device Developer Options, set `Animator duration scale` to `5x` (to inspect spring curve curvature) and `0x` (to verify accessible snap).

---

## Pitfalls

- **State Hoisting Inside Gestures**: Storing animation state outside `remember` or recreating `Animatable` on every recomposition.
- **Unstable LazyList Keys**: Omitting stable `key = { it.id }` in `LazyColumn` breaks `Modifier.animateItem()` and causes list items to visually teleport instead of animating.
- **Nested Gesture Collisions**: Forgetting to pass `.consume()` on horizontal drag prevents parent scroll containers from disambiguating vertical scrolls from horizontal swipes.

## Related
`kotlin-compose-foundations`, `kotlin-compose-liquid-glass`, `ui-accessibility`, `performance-profiling-budgets`.
