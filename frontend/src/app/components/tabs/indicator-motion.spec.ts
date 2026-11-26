import { vi } from 'vitest';
import { HorizontalIndicatorMotion } from './indicator-motion';

describe('Línea horizontal de selección', () => {
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });
  const rect = (left: number, width: number) => ({ left, width, top: 10, height: 3,
    right: left + width, bottom: 13, x: left, y: 10, toJSON: () => ({}) }) as DOMRect;

  function setup(reduced = false) {
    const media = Object.assign(new EventTarget(), { matches: reduced });
    vi.stubGlobal('matchMedia', vi.fn(() => media));
    const container = document.createElement('nav');
    const text = document.createElement('span');
    const line = document.createElement('span');
    const animations: Animation[] = [];
    const layout = { x: 16, width: 48 };
    container.getBoundingClientRect = () => rect(10, 400);
    text.getBoundingClientRect = () => rect(10 + layout.x - container.scrollLeft, layout.width);
    line.getBoundingClientRect = () => rect(10 + (parseFloat(line.style.transform.slice(11)) || 0)
      - container.scrollLeft, parseFloat(line.style.width) || 0);
    line.animate = vi.fn(() => {
      const animation = Object.assign(new EventTarget(), { cancel: vi.fn() }) as unknown as Animation;
      animations.push(animation);
      return animation;
    });
    return { motion: new HorizontalIndicatorMotion(), container, text, line, layout, media, animations };
  }

  it('sitúa la carga directa sin animar y mide seis opciones de distinto ancho, en ambas direcciones', () => {
    const { motion, container, text, line, layout } = setup();
    motion.position(container, text, line, true);
    expect(line.animate).not.toHaveBeenCalled();
    expect(line.style.transform).toBe('translateX(16px)');
    const sizes = [48, 92, 118, 58, 65, 170];
    for (const index of [1, 2, 3, 4, 5, 4, 3, 2, 1, 0]) {
      layout.x = index * 130 + 16;
      layout.width = sizes[index];
      motion.position(container, text, line, true);
      expect(line.style.width).toBe(`${sizes[index]}px`);
      expect(line.style.transform).toBe(`translateX(${layout.x}px)`);
    }
    expect(line.animate).toHaveBeenCalledTimes(10);
    expect(line.animate).toHaveBeenLastCalledWith(expect.arrayContaining([
      { transform: 'translateX(16px) scaleX(1.03)', offset: 0.4 },
      { transform: 'translateX(16px) scaleX(0.99)', offset: 0.8 },
      { transform: 'translateX(16px) scaleX(1)', offset: 1 },
    ]), { duration: 260, easing: 'ease-in-out' });
    motion.cancel();
  });

  it('parte del estado visible al interrumpir y no reinicia en notificaciones de scroll o tamaño sin cambios', () => {
    const { motion, container, text, line, layout, animations } = setup();
    motion.position(container, text, line, true);
    layout.x = 300;
    motion.position(container, text, line, true);
    line.getBoundingClientRect = () => rect(85, 60);
    layout.x = 16;
    motion.position(container, text, line, true);
    expect(animations[0].cancel).toHaveBeenCalled();
    expect(line.animate).toHaveBeenLastCalledWith(expect.arrayContaining([
      { transform: 'translateX(75px) scaleX(1.25)', offset: 0 },
    ]), expect.any(Object));
    container.scrollLeft = 100;
    motion.position(container, text, line, false);
    expect(animations[1].cancel).not.toHaveBeenCalled();
    layout.width = 55;
    motion.position(container, text, line, false);
    expect(animations[1].cancel).toHaveBeenCalled();
    expect(line.style.width).toBe('55px');
    expect(line.style.transform).toBe('translateX(16px)');
    motion.cancel();
  });

  it('respeta movimiento reducido inicial y durante la animación y oculta una selección no visible', () => {
    const { motion, container, text, line, layout, media, animations } = setup(true);
    motion.position(container, text, line, true);
    layout.x = 400;
    motion.position(container, text, line, true);
    expect(line.animate).not.toHaveBeenCalled();
    media.matches = false;
    layout.x = 16;
    motion.position(container, text, line, true);
    media.matches = true;
    media.dispatchEvent(new Event('change'));
    expect(animations[0].cancel).toHaveBeenCalled();
    expect(line.style.transform).toBe('translateX(16px)');
    motion.position(container, null, line, false);
    expect(line.style.visibility).toBe('hidden');
  });
});
