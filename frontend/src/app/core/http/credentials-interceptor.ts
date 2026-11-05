import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { API_BASE_URL, isApiRequest } from './api-config';

export const credentialsInterceptor: HttpInterceptorFn = (request, next) =>
  next(
    isApiRequest(request.url, inject(API_BASE_URL))
      ? request.clone({ withCredentials: true })
      : request,
  );
