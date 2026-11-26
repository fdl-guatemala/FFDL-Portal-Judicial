import { InjectionToken } from '@angular/core';
import { environment } from '../../../environments/environment';

export const LEGACY_PREVIEW_ENABLED = new InjectionToken<boolean>('LEGACY_PREVIEW_ENABLED', {
  providedIn: 'root',
  factory: () => environment.legacyPreviewEnabled,
});

export const LEGACY_PREPARATION_ENABLED = new InjectionToken<boolean>('LEGACY_PREPARATION_ENABLED', {
  providedIn: 'root',
  factory: () => environment.legacyPreparationEnabled,
});
