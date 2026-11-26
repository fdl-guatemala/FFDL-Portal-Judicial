export const INDICATOR_DURATION = 260;
export const INDICATOR_EASING = 'ease-in-out';
export const INDICATOR_STEPS = [
  { offset: 0.4, scale: 1.03 },
  { offset: 0.8, scale: 0.99 },
  { offset: 1, scale: 1 },
] as const;

export function indicatorScaleFrames(start: string): Keyframe[] {
  return [{ scale: start, offset: 0 },
    ...INDICATOR_STEPS.map(step => ({ scale: `${step.scale} 1`, offset: step.offset }))];
}

/** Horizontal underline; coordinates live in the scroller's content space. */
export class HorizontalIndicatorMotion {
  private destination?: { x: number; width: number };
  private animation?: Animation;
  private cleanup?: () => void;

  cancel() {
    this.cleanup?.();
    this.cleanup = undefined;
    this.animation?.cancel();
    this.animation = undefined;
  }

  position(container: HTMLElement, text: HTMLElement | null, line: HTMLElement, animate: boolean) {
    if (!text) {
      this.cancel();
      this.destination = undefined;
      line.style.visibility = 'hidden';
      return;
    }
    const bounds = container.getBoundingClientRect();
    const target = text.getBoundingClientRect();
    if (!target.width) return;
    const x = target.left - bounds.left - container.clientLeft + container.scrollLeft;
    const width = target.width;
    if (this.destination && Math.abs(this.destination.x - x) < 0.5
        && Math.abs(this.destination.width - width) < 0.5) return;
    // Capture the visible, possibly interrupted animation before canceling it.
    const previous = line.getBoundingClientRect();
    const oldX = previous.left - bounds.left - container.clientLeft + container.scrollLeft;
    const initialized = !!this.destination;
    this.cancel();
    this.destination = { x, width };
    line.style.width = `${width}px`;
    line.style.transform = `translateX(${x}px)`;
    line.style.visibility = 'visible';
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)');
    if (!animate || !initialized || !reduced || reduced.matches || typeof line.animate !== 'function') return;
    const animation = line.animate([
      { transform: `translateX(${oldX}px) scaleX(${previous.width / width})`, offset: 0 },
      ...INDICATOR_STEPS.map(step => ({
        transform: `translateX(${x}px) scaleX(${step.scale})`, offset: step.offset,
      })),
    ], { duration: INDICATOR_DURATION, easing: INDICATOR_EASING });
    this.animation = animation;
    const stop = () => { if (reduced.matches) this.cancel(); };
    const cleanup = () => reduced.removeEventListener('change', stop);
    this.cleanup = cleanup;
    reduced.addEventListener('change', stop);
    animation.addEventListener('finish', cleanup, { once: true });
  }
}
