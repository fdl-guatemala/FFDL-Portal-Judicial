// Build only for a disposable laboratory, served on the isolated API origin.
export const environment = {
  apiBaseUrl: '/api',
  csrfCookieName: '__Host-XSRF-TOKEN',
  legacyPreviewEnabled: true,
  legacyPreparationEnabled: true,
};
