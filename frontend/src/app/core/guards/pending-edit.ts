import { CanDeactivateFn } from '@angular/router';

export interface PendingEditor {
  canLeave(): boolean | Promise<boolean>;
}
export const pendingEditGuard: CanDeactivateFn<PendingEditor> = (component) => component.canLeave();
