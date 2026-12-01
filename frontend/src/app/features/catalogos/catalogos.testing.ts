import { NavigationEnd, Router } from '@angular/router';
import { filter, firstValueFrom } from 'rxjs';

export function esperarNavegacion(router: Router, destino: string) {
  return firstValueFrom(router.events.pipe(
    filter((evento) => evento instanceof NavigationEnd && evento.urlAfterRedirects === destino),
  ));
}
