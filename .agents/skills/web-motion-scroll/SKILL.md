---
name: web-motion-scroll
description: "Master professional web motion and kinetic physics: CSS linear() spring curves, GPU scroll-driven animations (animation-timeline), FLIP layout transitions, 3D magnetic hover physics, View Transitions API, WAAPI interruptible timelines, reduced-motion ergonomics and 120 FPS compositor rules. Use when the user wants animated sections, scroll effects, page transitions, micro-interactions or a more alive site."
domain: web
---

# Web Motion & Kinetic Physics Standard

Motion is functional communication and tactile physics, not cosmetic decoration. Every animation must establish spatial orientation, provide immediate tactile feedback, or explain state transformations without causing cognitive fatigue or layout thrashing.

```
Tactile Physics Budget (60-120 Hz):
• Instant micro-feedback (press, toggle, hover): 100–180 ms (spring damping ζ = 0.82–0.90)
• State transitions & alerts (dialogs, drawers, toasts): 250–380 ms (spring damping ζ = 0.75–0.85)
• Layout morphing & full-view choreography: 400–600 ms (critically damped or soft overshoot)
• Frame budget: 8.33 ms (120 Hz ProMotion) / 16.6 ms (60 Hz). Zero main-thread layout thrashing.
```

---

## 1. Physics Foundations: The CSS `linear()` Spring Generator

True physical springs feel responsive because they start with immediate velocity and decelerate naturally through harmonic oscillation:

$$m \frac{d^2x}{dt^2} + c \frac{dx}{dt} + k x = 0 \quad \text{where} \quad \zeta = \frac{c}{2\sqrt{km}}$$

Modern CSS allows hardware-accelerated spring curves on the compositor thread via `linear()` approximations with zero runtime JavaScript overhead:

```css
:root {
  /* Snappy Micro-interaction: Stiffness 450, Damping 32 (Underdamped ζ ≈ 0.78, crisp tactile snap) */
  --ease-spring-snappy: linear(
    0, 0.006, 0.025 2.8%, 0.101 6.1%, 0.539 18.9%, 0.721 25.3%, 0.849 31.5%,
    0.937 38.1%, 0.968 41.8%, 0.991 45.7%, 1.006 50.1%, 1.015 55%, 1.017 60.7%,
    1.008 72.3%, 1.002 81.9%, 1 100%
  );

  /* Bouncy / Playful: Stiffness 280, Damping 18 (Underdamped ζ ≈ 0.54, organic overshoot) */
  --ease-spring-bouncy: linear(
    0, 0.009, 0.035 2.1%, 0.141 4.4%, 0.723 12.9%, 0.938 16.7%, 1.017 19.1%,
    1.077 22.1%, 1.101 25.4%, 1.096 28.8%, 1.028 42.4%, 0.99 54.1%, 1.002 68.3%, 1 100%
  );

  /* Critically Damped: No overshoot, swift natural settling */
  --ease-spring-smooth: linear(
    0, 0.007, 0.029 2.2%, 0.118 4.7%, 0.625 14.4%, 0.826 20.7%, 0.927 27.9%,
    0.973 36.4%, 0.992 46.1%, 0.998 57.2%, 1 100%
  );

  --dur-fast: 220ms;
  --dur-base: 360ms;
  --dur-slow: 540ms;
}

/* Button tactile depression with instant response and spring recovery */
.interactive-surface {
  transition: transform var(--dur-fast) var(--ease-spring-snappy),
              box-shadow var(--dur-fast) ease-out;
  transform: translateZ(0); /* Force compositor layer */
  will-change: transform;
}
.interactive-surface:hover {
  transform: translateY(-2px) scale(1.02);
}
.interactive-surface:active {
  transform: translateY(1px) scale(0.97);
  transition-duration: 80ms; /* Fast compress on press */
}
```

---

## 2. Scroll-Driven GPU Animations (`animation-timeline`)

Scroll-driven animations synchronize purely with the scroll position on the compositor thread. They run smoothly at 120 FPS even when the JavaScript main thread is busy:

```css
/* Progress indicator linked to root scroll container */
.scroll-progress-bar {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: var(--accent, #3b82f6);
  transform-origin: 0% 50%;
  z-index: 1000;
  animation: scroll-grow linear both;
  animation-timeline: scroll(root);
}

@keyframes scroll-grow {
  from { transform: scaleX(0); }
  to { transform: scaleX(1); }
}

/* Scroll reveal with view() timeline (entry to cover range) */
@supports (animation-timeline: view()) {
  .scroll-reveal {
    animation: reveal-rise linear both;
    animation-timeline: view();
    animation-range: entry 10% cover 35%;
  }

  @keyframes reveal-rise {
    from {
      opacity: 0;
      transform: translateY(32px) scale(0.96);
    }
    to {
      opacity: 1;
      transform: translateY(0) scale(1);
    }
  }

  /* Parallax card with subtle depth shift (compositor only) */
  .parallax-depth {
    animation: parallax-shift linear both;
    animation-timeline: view();
    animation-range: entry 0% exit 100%;
  }

  @keyframes parallax-shift {
    from { transform: translateY(40px); }
    to { transform: translateY(-40px); }
  }
}

/* Fallback for browsers without animation-timeline: Throttled IntersectionObserver */
```

### Progressive Enhancement IO Fallback:
```javascript
if (!CSS.supports('animation-timeline', 'view()')) {
  const io = new IntersectionObserver((entries) => {
    entries.forEach(entry => {
      if (entry.isIntersecting) {
        entry.target.classList.add('is-visible');
        io.unobserve(entry.target);
      }
    });
  }, { threshold: 0.15, rootMargin: '0px 0px -50px 0px' });

  document.querySelectorAll('.scroll-reveal').forEach(el => io.observe(el));
}
```

---

## 3. High-Performance FLIP Layout Animations

When elements reorder, expand, or change grid positions, animating `width`, `height`, `top`, or `left` causes catastrophic layout thrashing. Use the **FLIP** technique (First, Last, Invert, Play) to animate purely via `transform`:

```javascript
/**
 * FLIP Animator: Smooth layout transitions without layout thrashing
 * @param {HTMLElement} element - Target DOM node
 * @param {Function} stateChangeFn - Callback mutating the DOM or classes
 * @param {Object} [options] - Spring duration and easing options
 */
export function animateFLIP(element, stateChangeFn, options = {}) {
  // 1. FIRST: Capture initial geometry
  const first = element.getBoundingClientRect();

  // 2. State change (DOM mutation, class toggle, reordering)
  stateChangeFn();

  // 3. LAST: Capture final geometry
  const last = element.getBoundingClientRect();

  // 4. INVERT: Calculate delta
  const deltaX = first.left - last.left;
  const deltaY = first.top - last.top;
  const deltaW = first.width / (last.width || 1);
  const deltaH = first.height / (last.height || 1);

  if (Math.abs(deltaX) < 0.5 && Math.abs(deltaY) < 0.5 &&
      Math.abs(deltaW - 1) < 0.01 && Math.abs(deltaH - 1) < 0.01) {
    return; // Geometry unchanged, skip animation
  }

  // 5. PLAY: Animate inverted transforms back to zero via WAAPI
  element.animate([
    {
      transformOrigin: 'top left',
      transform: `translate(${deltaX}px, ${deltaY}px) scale(${deltaW}, ${deltaH})`
    },
    {
      transformOrigin: 'top left',
      transform: 'none'
    }
  ], {
    duration: options.duration || 380,
    easing: options.easing || 'cubic-bezier(0.16, 1, 0.3, 1)',
    fill: 'both'
  });
}
```

---

## 4. 3D Magnetic Cursor Tilt & Specular Physics

Create tactile cards with dynamic perspective tilt and specular highlight tracking with linear interpolation (LERP) for frictionless inertia:

```javascript
export class MagneticTiltCard {
  constructor(element, maxAngle = 12) {
    this.el = element;
    this.maxAngle = maxAngle;
    this.bounds = null;
    this.target = { x: 0, y: 0 };
    this.current = { x: 0, y: 0 };
    this.rafId = null;

    this.onEnter = this.onEnter.bind(this);
    this.onMove = this.onMove.bind(this);
    this.onLeave = this.onLeave.bind(this);
    this.tick = this.tick.bind(this);

    this.init();
  }

  init() {
    this.el.style.transformStyle = 'preserve-3d';
    this.el.addEventListener('pointerenter', this.onEnter);
    this.el.addEventListener('pointermove', this.onMove);
    this.el.addEventListener('pointerleave', this.onLeave);
  }

  onEnter() {
    this.bounds = this.el.getBoundingClientRect();
    if (!this.rafId) this.rafId = requestAnimationFrame(this.tick);
  }

  onMove(e) {
    if (!this.bounds) this.bounds = this.el.getBoundingClientRect();
    const x = (e.clientX - this.bounds.left) / this.bounds.width; // 0..1
    const y = (e.clientY - this.bounds.top) / this.bounds.height; // 0..1
    this.target.x = (x - 0.5) * 2; // -1..1
    this.target.y = (y - 0.5) * 2;
    // Set custom properties for specular lighting sheen
    this.el.style.setProperty('--sheen-x', `${(x * 100).toFixed(1)}%`);
    this.el.style.setProperty('--sheen-y', `${(y * 100).toFixed(1)}%`);
  }

  onLeave() {
    this.target = { x: 0, y: 0 };
  }

  tick() {
    // Linear interpolation factor (damping)
    const factor = 0.12;
    this.current.x += (this.target.x - this.current.x) * factor;
    this.current.y += (this.target.y - this.current.y) * factor;

    const rotX = (-this.current.y * this.maxAngle).toFixed(2);
    const rotY = (this.current.x * this.maxAngle).toFixed(2);

    this.el.style.transform = `perspective(1000px) rotateX(${rotX}deg) rotateY(${rotY}deg)`;

    const isSettled = Math.abs(this.target.x - this.current.x) < 0.001 &&
                      Math.abs(this.target.y - this.current.y) < 0.001;

    if (!isSettled || this.target.x !== 0 || this.target.y !== 0) {
      this.rafId = requestAnimationFrame(this.tick);
    } else {
      this.el.style.transform = 'none';
      this.rafId = null;
    }
  }

  destroy() {
    cancelAnimationFrame(this.rafId);
    this.el.removeEventListener('pointerenter', this.onEnter);
    this.el.removeEventListener('pointermove', this.onMove);
    this.el.removeEventListener('pointerleave', this.onLeave);
  }
}
```

```css
/* Accompanying specular sheen on the card */
.tilt-card {
  position: relative;
  overflow: hidden;
  will-change: transform;
}
.tilt-card::before {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: radial-gradient(
    circle at var(--sheen-x, 50%) var(--sheen-y, 50%),
    rgba(255, 255, 255, 0.18) 0%,
    transparent 65%
  );
  opacity: 0;
  transition: opacity 250ms ease;
}
.tilt-card:hover::before {
  opacity: 1;
}
```

---

## 5. View Transitions API with Shared Elements

The View Transitions API morphs elements seamlessly between state updates and cross-document page changes:

```javascript
export function navigateWithTransition(updateDomCallback) {
  // Graceful fallback for browsers without API or users preferring reduced motion
  if (!document.startViewTransition || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    updateDomCallback();
    return;
  }

  const transition = document.startViewTransition(async () => {
    await updateDomCallback();
  });

  transition.ready.then(() => {
    // Optional: trigger sound, haptic or secondary effects
  });
}
```

```css
/* Multi-page cross-document transitions */
@view-transition {
  navigation: auto;
}

/* Unique transition identifier on the shared hero asset */
.hero-thumbnail {
  view-transition-name: active-hero-image;
}

/* Custom morphing timing and spring curves for View Transitions */
::view-transition-old(active-hero-image),
::view-transition-new(active-hero-image) {
  animation-duration: 380ms;
  animation-timing-function: cubic-bezier(0.16, 1, 0.3, 1);
  mix-blend-mode: normal;
}
```

---

## 6. Rubber-Band Drag Physics for Gestures

For drawers, swipe-to-dismiss cards, or pull-to-refresh, calculate physical resistance when dragged past constraints using Apple's logarithmic tension function:

$$f(x) = \frac{x \cdot \text{dimension}}{x + \text{dimension}}$$

```javascript
/**
 * Rubber-band resistance calculation
 * @param {number} delta - Unconstrained pointer displacement (px)
 * @param {number} dimension - Container boundary dimension (px)
 * @param {number} [constant=0.55] - Elastic tension factor
 * @returns {number} Resisted displacement
 */
export function rubberBand(delta, dimension, constant = 0.55) {
  if (dimension <= 0) return 0;
  const absDelta = Math.abs(delta);
  const resisted = (absDelta * dimension * constant) / (dimension + absDelta * constant);
  return delta < 0 ? -resisted : resisted;
}
```

---

## 7. Performance & 120 FPS Discipline

1. **Animate Only Transform & Opacity**: Never animate `width`, `height`, `margin`, `top`, `left`, `bottom`, `right`, or large `box-shadow` or `filter: blur()`. Doing so triggers layout and paint on every single frame.
2. **`will-change` Lifecycle**:
   - Set `will-change: transform` only on pointer focus, hover, or gesture initiation.
   - Remove `will-change` immediately on `transitionend` or pointer leave to free video memory.
3. **Offscreen Animation Pausing**:
   - Use an `IntersectionObserver` to pause continuous CSS animations (`animation-play-state: paused`) or canvas loops when the container is scrolled out of view.
4. **Sub-pixel Anti-Aliasing**:
   - Prevent text blurriness during transforms: apply `backface-visibility: hidden` and `transform: translateZ(0)`.

---

## 8. Accessible Motion: Reduced Motion Strategy

Do not merely delete all animations under `prefers-reduced-motion: reduce`. Sudden abrupt visual pops can cause confusion. Replace large spatial displacement (slides, scale, spins) with gentle, instant opacity fades:

```css
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
    transition-duration: 0.01ms !important;
    scroll-behavior: auto !important;
  }

  /* Preserve gentle opacity crossfade for spatial context */
  .fade-context {
    transition: opacity 120ms ease-out !important;
  }
}
```

---

## ## Verify

1. **DevTools Rendering & FPS Meter**:
   - Open Chrome DevTools -> `More tools` -> `Rendering`. Enable `Paint flashing` and `Layout Shift Regions`.
   - Verify: No green paint flashes appear during scroll or hover animations.
2. **Performance Profile & Frame Budget**:
   - Record a 5-second interaction trace in Chrome DevTools Performance panel under **4x CPU Slowdown**.
   - Verify: Frame duration is consistently under 8.33 ms (120 Hz) or 16.6 ms (60 Hz). No `Recalculate Style` or `Layout` tasks during movement.
3. **Reduced Motion Emulation**:
   - In DevTools Command Menu (`Ctrl+Shift+P`), run `Emulate CSS prefers-reduced-motion: reduce`.
   - Verify: All large spatial shifts and continuous loops cease immediately.
4. **Stress Test**:
   - Rapidly interrupt animations mid-flight (repeated fast clicking/hovering). Ensure transforms do not glitch, snap abruptly, or retain offset state.

---

## Pitfalls

- **Transform Root Trap**: Elements with `position: fixed` become anchored to their transformed ancestor instead of the viewport. Keep overlays and fixed headers outside transformed containers.
- **Display None to Block**: Animating directly from `display: none` ignores transitions. Use `@starting-style` and `transition-behavior: allow-discrete` in modern browsers or toggle an `.is-open` class with opacity/transform.
- **Uncontrolled Resize Listeners**: Never bind scroll or mouse animations to raw unthrottled `scroll` or `mousemove` events. Always use passive listeners with `requestAnimationFrame` or CSS scroll timelines.

## Related
`web-liquid-glass-css`, `html-site-builder`, `css-modern-layout`, `performance-profiling-budgets`, `ui-accessibility`.
