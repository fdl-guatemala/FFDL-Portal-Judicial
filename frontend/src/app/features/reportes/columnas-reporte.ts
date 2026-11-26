import { DOCUMENT } from '@angular/common';
import {
  Component,
  DestroyRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { ColumnaReporte } from '../../core/services/reportes-api';
import { mover } from './reportes-config';

function textoBusqueda(texto: string) {
  return texto.normalize('NFD').replace(/\p{M}/gu, '').toLocaleLowerCase('es-GT');
}

@Component({
  selector: 'app-columnas-reporte',
  templateUrl: './columnas-reporte.html',
  styleUrl: './columnas-reporte.scss',
})
export class ColumnasReporte {
  private readonly documento = inject(DOCUMENT);
  private readonly injector = inject(Injector);
  private readonly escritorio = this.documento.defaultView?.matchMedia?.('(min-width: 901px)');
  private arrastre?: { puntero: number; clave: string; lista: HTMLElement };

  readonly campos = input.required<ColumnaReporte[]>();
  readonly seleccion = input.required<string[]>();
  readonly seleccionChange = output<string[]>();
  readonly consulta = signal('');
  readonly abiertos = signal(this.escritorio?.matches ?? false);
  readonly destino = signal('');
  readonly anuncio = signal('');
  readonly disponibles = computed(() => {
    const consulta = textoBusqueda(this.consulta().trim());
    return this.campos().filter((campo) => textoBusqueda(campo.etiqueta).includes(consulta));
  });
  readonly ordenadas = computed(() => {
    const campos = new Map(this.campos().map((campo) => [campo.clave, campo]));
    return this.seleccion()
      .map((clave) => campos.get(clave))
      .filter((campo) => campo !== undefined);
  });

  constructor() {
    const cambio = (evento: MediaQueryListEvent) => this.abiertos.set(evento.matches);
    this.escritorio?.addEventListener('change', cambio);
    inject(DestroyRef).onDestroy(() => this.escritorio?.removeEventListener('change', cambio));
  }

  alternar(clave: string, incluida: boolean) {
    this.seleccionChange.emit(
      incluida ? [...this.seleccion(), clave] : this.seleccion().filter((item) => item !== clave),
    );
  }

  seleccionarTodas() {
    const seleccionadas = this.seleccion();
    if (seleccionadas.length === this.campos().length) return;
    this.seleccionChange.emit([
      ...seleccionadas,
      ...this.campos()
        .map((campo) => campo.clave)
        .filter((clave) => !seleccionadas.includes(clave)),
    ]);
    this.anuncio.set('Todas las columnas seleccionadas.');
  }

  quitarTodas() {
    if (!this.seleccion().length) return;
    this.seleccionChange.emit([]);
    this.anuncio.set('Se quitaron todas las columnas.');
  }

  moverConBoton(indice: number, delta: number, evento: MouseEvent) {
    const seleccion = this.seleccion();
    const orden = mover(seleccion, indice, delta);
    if (orden === seleccion) return;
    const boton = evento.currentTarget as HTMLButtonElement;
    this.reordenar(orden, indice + delta);
    afterNextRender(
      () => {
        boton.focus({ preventScroll: true });
        boton.scrollIntoView({ block: 'nearest', inline: 'nearest' });
      },
      { injector: this.injector },
    );
  }

  iniciarArrastre(evento: PointerEvent, clave: string, lista: HTMLElement) {
    if (evento.button !== 0 || !evento.isPrimary || this.seleccion().length < 2) return;
    (evento.currentTarget as HTMLElement).setPointerCapture(evento.pointerId);
    this.arrastre = { puntero: evento.pointerId, clave, lista };
    this.destino.set(clave);
  }

  actualizarArrastre(evento: PointerEvent) {
    const arrastre = this.arrastre;
    if (!arrastre || arrastre.puntero !== evento.pointerId) return;
    const { lista } = arrastre;
    const limites = lista.getBoundingClientRect();
    if (
      evento.clientX < limites.left ||
      evento.clientX > limites.right ||
      evento.clientY < limites.top ||
      evento.clientY > limites.bottom
    ) {
      this.destino.set('');
      return;
    }
    if (evento.clientY < limites.top + 20) lista.scrollTop -= 12;
    if (evento.clientY > limites.bottom - 20) lista.scrollTop += 12;
    const fila = this.documento
      .elementFromPoint(evento.clientX, evento.clientY)
      ?.closest<HTMLElement>('[data-columna]');
    this.destino.set(fila && lista.contains(fila) ? (fila.dataset['columna'] ?? '') : '');
  }

  soltar(evento: PointerEvent) {
    const arrastre = this.arrastre;
    if (!arrastre || arrastre.puntero !== evento.pointerId) return;
    this.actualizarArrastre(evento);
    const orden = [...this.seleccion()];
    const origen = orden.indexOf(arrastre.clave);
    const destino = orden.indexOf(this.destino());
    this.cancelarArrastre();
    if (origen < 0 || destino < 0 || origen === destino) return;
    orden.splice(origen, 1);
    orden.splice(destino, 0, arrastre.clave);
    this.reordenar(orden, destino);
  }

  cancelarArrastre() {
    this.arrastre = undefined;
    this.destino.set('');
  }

  private reordenar(orden: string[], indice: number) {
    const campo = this.campos().find((columna) => columna.clave === orden[indice]);
    this.seleccionChange.emit(orden);
    this.anuncio.set(campo?.etiqueta + ': posición ' + (indice + 1) + ' de ' + orden.length + '.');
  }
}
