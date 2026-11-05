import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';
import { routes } from './app.routes';
import { provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { credentialsInterceptor } from './core/http/credentials-interceptor';
import { apiErrorInterceptor } from './core/http/api-error';
import { environment } from '../environments/environment';
import { sessionInterceptor } from './core/http/session-interceptor';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    provideHttpClient(
      withXsrfConfiguration({ cookieName: environment.csrfCookieName, headerName: 'X-XSRF-TOKEN' }),
      withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
    ),
  ],
};
