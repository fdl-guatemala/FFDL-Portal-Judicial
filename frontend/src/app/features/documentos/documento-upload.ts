import { Component, inject, input, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { DocumentosApi } from '../../core/services/documentos-api';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Message } from '../../components/message/message';
import { DocumentoMetadatos } from '../../core/services/ficha-api';

const MAX_FILE_SIZE = 10 * 1024 * 1024;
const ALLOWED_TYPES = new Set(['application/pdf', 'image/jpeg', 'image/png']);

@Component({
  selector: 'app-documento-upload',
  imports: [DecimalPipe, Message],
  template: `
    <form class="document-upload" (submit)="submit($event)" novalidate>
      <label class="file-dropzone" for="document-file">
        <span class="upload-icon" aria-hidden="true">↑</span>
        <strong>{{ selected() ? 'Archivo seleccionado' : 'Seleccionar documento' }}</strong>
        <small>PDF, JPG/JPEG o PNG · máximo 10 MB</small>
      </label>
      <input
        id="document-file"
        class="visually-hidden"
        type="file"
        accept="application/pdf, image/jpeg, image/png"
        (change)="select($event)"
        [disabled]="loading()"
      />
      @if (selected(); as file) {
        <p class="selected-file">{{ file.name }} · {{ file.size | number }} bytes</p>
      }
      <label class="field-label" for="document-category">Categoría</label>
      <select
        id="document-category"
        [value]="categoryId()"
        (change)="categoryId.set(selectValue($event))"
        (focus)="loadCategories()"
        [disabled]="loading()"
        required
      >
        <option value="0">Seleccione una categoría</option>
        @if (categoriesLoading()) {
          <option disabled>Cargando categorías…</option>
        }
        @for (option of categories(); track option.id) {
          <option [value]="option.id">{{ option.nombre }}</option>
        }
      </select>
      <app-message [text]="error()" [error]="true" />
      <button type="submit" [disabled]="loading() || !selected() || !categoryId()">
        {{ loading() ? 'Cargando…' : 'Subir documento' }}
      </button>
    </form>
  `,
  styles: `
    .document-upload {
      display: grid;
      gap: 16px;
      padding: 18px;
      border: 1px solid #e0e6ef;
      border-radius: 10px;
      background: #fff;
    }
    .field-label {
      color: #526581;
      font-size: 12px;
      font-weight: 600;
    }
    .file-dropzone {
      display: grid;
      justify-items: center;
      gap: 5px;
      padding: 20px 14px;
      border: 1px dashed #9aabc0;
      border-radius: 9px;
      color: #00234b;
      cursor: pointer;
      text-align: center;
      transition: background-color 0.12s ease, border-color 0.12s ease;
    }
    .file-dropzone:hover,
    .file-dropzone:focus-within {
      border-color: #00234b;
      background: #edf3fa;
    }
    .upload-icon {
      font-size: 22px;
      font-weight: 700;
    }
    .file-dropzone small {
      color: #526581;
      font-size: 11px;
    }
    select {
      width: 100%;
      min-height: 38px;
      padding: 8px 10px;
      border: 1px solid #c9d3df;
      border-radius: 7px;
      color: #00234b;
      font-size: 12px;
      background: #fff;
    }
    .visually-hidden {
      position: absolute;
      width: 1px;
      height: 1px;
      padding: 0;
      margin: -1px;
      overflow: hidden;
      clip: rect(0, 0, 0, 0);
      white-space: nowrap;
      border: 0;
    }
    .selected-file {
      margin: 0;
      color: #526581;
      font-size: 12px;
      overflow-wrap: anywhere;
    }
    button {
      width: fit-content;
      margin: 0;
      padding: 9px 14px;
      border: 1px solid #00234b;
      border-radius: 7px;
      background: #00234b;
      color: #fff;
      font-size: 12px;
      font-weight: 700;
    }
    button:hover:not(:disabled) {
      background: #163d68;
    }
    button:disabled {
      cursor: not-allowed;
      opacity: 0.6;
    }
  `,
})
export class DocumentoUpload {
  private readonly api = inject(DocumentosApi);
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  readonly casoId = input.required<number>();
  readonly demandadoId = input<number | undefined>(undefined);
  readonly uploaded = output<DocumentoMetadatos>();
  readonly selected = signal<File | null>(null);
  readonly categoryId = signal(0);
  readonly categories = signal<{ id: number; nombre: string }[]>([]);
  readonly categoriesLoading = signal(false);
  readonly loading = signal(false);
  readonly error = signal('');

  loadCategories() {
    if (this.categories().length || this.categoriesLoading()) return;
    this.categoriesLoading.set(true);
    this.http.get<{ id: number; nombre: string }[]>(apiUrl(this.base, 'categorias-documentos')).subscribe({
      next: (categories) => {
        this.categories.set(categories);
        this.categoriesLoading.set(false);
      },
      error: () => {
        this.categoriesLoading.set(false);
        this.error.set('No se pudieron cargar las categorías de documentos.');
      },
    });
  }

  select(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0] ?? null;
    this.error.set('');
    this.selected.set(null);
    if (!file) return;
    this.loadCategories();
    if (!ALLOWED_TYPES.has(file.type)) {
      this.error.set('Solo se permiten archivos PDF, JPG/JPEG y PNG.');
      return;
    }
    if (file.size > MAX_FILE_SIZE) {
      this.error.set('El archivo no puede superar los 10 MB.');
      return;
    }
    this.selected.set(file);
  }

  selectValue(event: Event) {
    return Number((event.target as HTMLSelectElement).value);
  }

  submit(event: Event) {
    event.preventDefault();
    const file = this.selected();
    if (!file || this.loading()) return;
    this.loading.set(true);
    this.error.set('');
    this.api.subirDocumento(file, this.casoId(), this.categoryId(), this.demandadoId()).subscribe({
      next: (documento) => {
        this.loading.set(false);
        this.selected.set(null);
        this.categoryId.set(0);
        this.uploaded.emit(documento);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.error.set(
          error instanceof ApiError ? error.message : 'No se pudo subir el documento.',
        );
      },
    });
  }
}
